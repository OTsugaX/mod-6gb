# RustBoost v0.2.0 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Eliminate GC pauses >300 ms (measured 324–475 ms in bench) and add the two cheap visual wins, delivering RustBoost v0.2.0 testable in the ATM10SKY bench.

**Architecture:** New `GcPauseMonitor` samples `GarbageCollectorMXBean` deltas each second (same cadence as `MemoryGovernor`), converts pause-time into a duty-cycle + max-pause signal, and feeds levels into the existing `MemoryGovernor` ladder. The orphan `frustumMask` Rust kernel gets declared and wired through `Kernels` (with Java fallback + smoke parity). Shadow/nametag culling is one extra client mixin hook. Rebrand is config/metadata only.

**Tech Stack:** Java 21, NeoForge 21.1.268 (ModDevGradle), Rust cdylib (existing `native/rustboost`), plain-Java test harness in `tools/` (no JUnit — follow existing `MemoryGovernorCheck`/`JniSmokeTest` pattern).

**Spec:** `docs/superpowers/specs/2026-12-13-rustboost-8gb-600mods-design.md` (items 1, 5, 6 + rebrand; items 2 tick-throttle and 3 memory-hygiene are explicitly DEFERRED to v0.3 — tick-throttle awaits the farms-rule decision, hygiene awaits a ≥5% measurable-gain gate with FerriteCore already in the pack).

## Global Constraints

- ModID stays `rustboost` (renaming breaks configs); public displayName becomes `The Janitor`
- Minecraft 1.21.1, NeoForge 21.1.268, Java 21, Gradle wrapper only (`./gradlew`, with `JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64` on the Codespace)
- MIT license preserved; no new dependencies (zero-dep policy of the mod)
- Mixins: client section only, `remap = false` where the existing one uses it, `defaultRequire: 1`
- Every native kernel keeps its Java fallback twin and `nativeCalls`/`fallbackCalls` counters
- Config file stays `config/rustboost.properties`; new keys appended with sane defaults (mod must behave as v0.1 if keys absent)
- Bench target: 0 GC pauses >300 ms in a 30 min session; no FPS regression vs v0.1 (63–78 fps combat)

## Review Focus

1. **G1 Young vs Old counting** — Young GCs fire often and harmlessly; if the monitor reacts to every young pause the view distance oscillates (the anti-goal). Expected: young pauses count toward the duty-cycle rate but cannot alone trigger CRITICAL. Test in Task 1.
2. **Beans without G1** (e.g., SerialGC in tests/CI) — expected: monitor reports zeros, governor behaves exactly as v0.1. Test in Task 1.
3. **`frustumMask` JNI signature mismatch** — the .so export exists but was never declared; a wrong signature crashes the JVM at first call. Expected: signature read from `native/rustboost/src/lib.rs`, parity-checked against Java fallback in `JniSmokeTest` before any game run. Test in Task 2.
4. **Config keys absent** (existing installs) — expected: v0.2 keys default on with v0.1-compatible behavior; nothing NPEs on first load. Test in Task 1.
5. **Shadow culling on named/glowing entities** — the never-cull list (own entity, named, glowing, vehicle) must still render shadows/nametags. Expected: those entities keep full render. Manual check in Task 3 checklist.

---

### Task 1: GcPauseMonitor + integration into MemoryGovernor

**Files:**
- Create: `src/main/java/com/rustboost/opt/GcPauseMonitor.java`
- Modify: `src/main/java/com/rustboost/opt/MemoryGovernor.java` (call monitor in `tick()`, merge level, statusLine)
- Modify: `src/main/java/com/rustboost/opt/TuningConfig.java` (new keys)
- Create: `tools/GcGovernorCheck.java`

**Interfaces:**
- Produces: `GcPauseMonitor.sample()` → `void`; `GcPauseMonitor.rateMsPerSec()` → `double`; `GcPauseMonitor.maxRecentPauseMs()` → `double`; `GcPauseMonitor.level()` → `MemoryGovernor.Level`; `GcPauseMonitor.configure(boolean enabled, double targetMs)` → `void`
- Produces: `MemoryGovernor` reads monitor level; when monitor says HIGH/CRITICAL it shares the existing ladder (HIGH → -1 chunk/s, CRITICAL → straight to `minDistance`), and `statusLine()` gains `gcRate=%.0fms/s gcMax=%.0fms`
- Consumes: existing `MemoryGovernor.Level`, `TuningConfig.applyConfig` pattern

- [ ] **Step 1: Write the failing test** — `tools/GcGovernorCheck.java` with a pure static classifier under test:

```java
// GcPauseMonitor.classify(double rateMsPerSec, double maxPauseMs, double targetMs, Level current)
// returns Level: CRITICAL if maxPauseMs > 2*targetMs; HIGH if rateMsPerSec > targetMs;
// CALM if rateMsPerSec < 0.5*targetMs; else keep current.
check("young-only flood keeps current or HIGH, never CRITICAL from rate alone",
      GcPauseMonitor.classify(250, 120, 200, Level.MEDIUM) == Level.HIGH);
check("one 450ms pause with calm rate goes CRITICAL",
      GcPauseMonitor.classify(50, 450, 200, Level.CALM) == Level.CRITICAL);
check("calm rate and small pauses keep CALM",
      GcPauseMonitor.classify(30, 90, 200, Level.CALM) == Level.CALM);
check("no beans / zero data stays v0.1 behavior",
      GcPauseMonitor.classify(0, 0, 200, Level.MEDIUM) == Level.MEDIUM);
```

Run: `javac -cp build/classes/java/main -d build/classes/check tools/GcGovernorCheck.java && java -cp build/classes/java/main:build/classes/check tools.GcGovernorCheck`
Expected: FAIL (GcPauseMonitor does not exist)

- [ ] **Step 2: Implement `GcPauseMonitor`** — poll `ManagementFactory.getGarbageCollectorMXBeans()` inside `sample()` (called from `MemoryGovernor.tick()`'s existing 1 Hz gate); keep last collection counts+times per bean in `long[]`; compute delta pause ms over the sample window → `rateMsPerSec` (duty cycle, window-normalized), track max individual pause delta in a 60 s ring. `classify()` exactly as the test pins. Bean-side split: if a bean's name contains "G1 Old" or "Full", its pauses may raise CRITICAL directly; "Young"/"G1 Young" contributes to rate but caps at HIGH.
- [ ] **Step 3: Wire into `MemoryGovernor`** — in `retune()`, after the heap-based level: `Level gcLevel = GcPauseMonitor.level(); if (gcLevel.ordinal() > level.ordinal()) level = gcLevel;`. Add config keys `gcPauseControl=true`, `gcPauseTargetMs=200` (append to `TuningConfig`, defaults applied when absent). Extend `statusLine()` with the `gcRate`/`gcMax` fields.
- [ ] **Step 4: Run test to verify it passes** — same command, Expected: PASS (4/4 checks)
- [ ] **Step 5: Build the jar** — `./gradlew build --no-daemon` (JAVA_HOME=21). Expected: `BUILD SUCCESSFUL`, jar in `build/libs/`
- [ ] **Step 6: Commit**

```bash
git add -A && git commit -m "v0.2: GC-aware MemoryGovernor (pause duty-cycle + max-pause levels)"
```

---

### Task 2: Wire the orphan `frustumMask` native kernel

**Files:**
- Modify: `src/main/java/com/rustboost/nativebridge/NativeLib.java` (declare `frustumMask`)
- Modify: `src/main/java/com/rustboost/nativebridge/Kernels.java` (routing + `javaFrustumMask` fallback + counters)
- Modify: `tools/JniSmokeTest.java` (parity check native vs fallback)
- Reference: `native/rustboost/src/lib.rs` (exact JNI signature of `Java_com_rustboost_nativebridge_NativeLib_frustumMask`)

**Interfaces:**
- Produces: `Kernels.frustumMask(double px, double py, double pz, double radius, double[] xs, double[] ys, double[] zs, int count, long[] mask) → int` (same shape family as `distMask`; exact types adjusted to match the Rust export read from `lib.rs`)
- Consumes: `NativeLib.load()`, `Kernels` counters pattern, `CullCache.refresh` (optional call site)

- [ ] **Step 1: Read the Rust export** — `grep -n "frustumMask" native/rustboost/src/lib.rs` and note exact parameter types/order. If the Rust side is incomplete or incompatible with `CullCache`'s batch, STOP: remove the export from `lib.rs`/`Cargo` instead (document in commit), and skip to the removal test (smoke test asserts absence is fine).
- [ ] **Step 2: Add parity check to `tools/JniSmokeTest.java`** — build a small entity array (positions in front of/behind a fake frustum), run native and `javaFrustumMask`, assert identical masks. Run: `javac -cp build/classes/java/main -d build/classes/smoke tools/JniSmokeTest.java && java -cp ... com.rustboost.nativebridge.JniSmokeTest` Expected: FAIL (method undeclared)
- [ ] **Step 3: Declare in `NativeLib` + route in `Kernels`** with Java fallback twin implementing the same mask semantics as `javaDistMask` (distance + frustum planes already computed client-side).
- [ ] **Step 4: Run smoke test** Expected: PASS (native == fallback on all sampled points)
- [ ] **Step 5: Build + commit**

```bash
./gradlew build --no-daemon && git add -A && git commit -m "v0.2: wire frustumMask native kernel with Java fallback and smoke parity"
```

---

### Task 3: Shadow + nametag distance culling (client mixin)

**Files:**
- Modify: `src/main/java/com/rustboost/mixin/EntityRenderDispatcherMixin.java` (second injection: shadow radius render + nametag path, gated by `Tuning.entityCullDistance()` and the existing never-cull list)
- Modify: `src/main/resources/rustboost.mixins.json` (no new entries if reusing the existing mixin class; add only if a new target class is needed)

**Interfaces:**
- Consumes: `Tuning.isEnabled()`, `Tuning.entityCullDistance()`, `CullCache.shouldCull(entity)` (existing)
- Produces: shadows and nametags suppressed for culled entities only; never-cull entities unaffected

- [ ] **Step 1: Extend the mixin** — cancel shadow when `shouldCull(entity)` already true for that frame (reuse the same cache the render skip uses, no second native call); cancel nametag when entity distance > `entityCullDistance`. One line each in the approach: shadow is inside the same dispatcher render path, so the existing `shouldRender` cancellation may already cover it — verify by reading the target method; only add a separate injector if shadows render through a different entry point.
- [ ] **Step 2: Build** — `./gradlew build --no-daemon` Expected: SUCCESS
- [ ] **Step 3: Manual game checklist** (on the bench VM with `runClient` or the packaged jar in the instance): zombies far away cast no shadow/nametag; a named pet and a glowing item at the same distance still show theirs; `/rustboost off` restores all.
- [ ] **Step 4: Commit**

```bash
git add -A && git commit -m "v0.2: shadow and nametag culling for culled entities"
```

---

### Task 4: Rebrand "The Janitor" + version 0.2.0

**Files:**
- Modify: `src/main/resources/META-INF/neoforge.mods.toml` (displayName `The Janitor`, description marketing text, version field via gradle.properties)
- Modify: `gradle.properties` (`mod_version=0.2.0`)
- Modify: `src/main/resources/assets/rustboost/lang/en_us.json` (keys mention The Janitor)

**Interfaces:**
- Produces: jar name `rustboost-0.2.0.jar` (archivesName unchanged `rustboost`), in-game Mods screen shows The Janitor

- [ ] **Step 1: Edit metadata** — displayName + description:
  *"The Janitor watches your frames and sweeps away what no one is looking at - entities, particles, chunks. Rust-fast, Java-safe, potato-approved."*
- [ ] **Step 2: Bump version, build** — `./gradlew build --no-daemon` Expected: `rustboost-0.2.0.jar`
- [ ] **Step 3: Commit**

```bash
git add -A && git commit -m "v0.2.0: rebrand The Janitor + marketing description"
```

---

### Task 6: Painel de chat legível (v0.2.2) — LAYOUT DO DONO (bars)

**Files:**
- Create: `src/main/java/com/rustboost/command/Panel.java` (helper: cores, barras proporcionais, semáforos)
- Modify: `src/main/java/com/rustboost/command/RustBoostCommand.java` (status/memory/stats usam o painel)

**Layout aprovado (barras proporcionais — design do dono):**
```
  ✦ THE JANITOR v0.2.1
  ● LIGADO · Motor Rust ATIVO

  ◆ CLIENTE
  ████████████ FPS 60/60 · 16.7ms
  Varredura 96 blocos
  Limpas 0 entidades

  ◆ MUNDO
  ▍█████ Tick 2.4ms / 50ms
  Render 8 chunks

  ◆ MEMÓRIA
  █████▌█████ Heap 4.7/10 GB · 47% CALMA
  GC 0ms/s · pior pausa 0ms
```

**Regras das barras (proporcionais, verdes + cinza):**
- FPS: preenchido = fps/alvo (cap no alvo)
- Tick: preenchido = ms/tick ÷ 50ms (quase vazio = ótimo)
- Heap: preenchido = uso/max heap
- Cor da barra por limiar: verde <70%, amarelo 70-85%, vermelho >85%

**Risco de render a testar primeiro no jogo:** ▮/█ podem não alinhar na fonte
proporcional do chat MC — testar `█ ▌ ░ ▪` e fallback para `# -` se falhar.
- [ ] Implementar → testar glifo no jogo → build → deploy → commit `v0.2.2: painel The Janitor`

---



**Files:**
- Modify: `docs/sessao-2-rustboost.md` (append v0.2.0 test plan)
- Create: `docs/sessao-3-v0.2-gc.md` (test protocol: same route, target 0 pauses >300 ms)

**Interfaces:**
- Consumes: bench VM `rustboost-test-x5v9q9p6vwv6cv7g9`, deploy steps already used (cp jar to `~/atm10sky/mods/`, rsync to Prism, wipe `world`, tmux restart)

- [ ] **Step 1: rsync source fix + rebuild on the VM** (Java 21 export + cargo PATH, as run on 2026-12-14)
- [ ] **Step 2: Deploy jar** server `mods/` + local Prism, wipe `world`, restart, verify `rustboost status` shows `gcRate`/`gcMax` fields
- [ ] **Step 3: Update protocol docs** with the v0.2 acceptance line: *0 pauses >300 ms in 30 min, FPS combat ≥ 63, no oscillation (view distance changes < 6/hour)*
- [ ] **Step 4: Commit + push**

```bash
git add -A && git commit -m "docs: v0.2.0 bench protocol" && git push origin master
```
