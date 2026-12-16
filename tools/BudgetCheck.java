import com.rustboost.opt.MemoryGovernor;
import com.rustboost.opt.ParticleBudget;
import com.rustboost.opt.Profiles;
import com.rustboost.opt.ViewBudget;

/** Headless check of the FPS view budget, the particle budget and the profiles. */
public final class BudgetCheck {
    private static int checks;
    private static int failures;

    public static void main(String[] args) {
        double target = 1000.0 / 60.0; // 60 fps target

        ViewBudget.setBase(10);
        expect("base is set", 10, ViewBudget.base());
        expect("cap starts at base", 10, ViewBudget.cap());

        // Two seconds of 30 fps is not enough: the budget waits 3 seconds.
        slow(2, target);
        expect("no drop before 3 s", 10, ViewBudget.cap());
        slow(1, target);
        expect("one chunk dropped after 3 s", 9, ViewBudget.cap());

        // Good frames must not grow it back quickly.
        fast(7, target);
        expect("no grow before 8 s", 9, ViewBudget.cap());
        fast(1, target);
        expect("one chunk back after 8 s", 10, ViewBudget.cap());

        // Never above the base.
        fast(30, target);
        expect("never above base", 10, ViewBudget.cap());

        // Memory pressure wins over the FPS budget.
        expect("memory lower wins", 6, ViewBudget.effective(6));
        expect("base is the ceiling", 10, ViewBudget.effective(12));

        // FPS pressure wins when it is below the memory value.
        slow(3, target);
        expect("cap dropped under memory", 9, ViewBudget.effective(12));
        ViewBudget.setBase(10);

        // Off gives the memory value straight back.
        ViewBudget.setEnabled(false);
        expect("off ignores the cap", 12, ViewBudget.effective(12));
        ViewBudget.setEnabled(true);
        expect("on uses the cap again", 10, ViewBudget.effective(12));

        // Simulate saved slider edits while the temporary cap is active.
        ViewBudget.observeClientBase(14);
        slow(3, target);
        ViewBudget.observeClientBase(14);
        expect("stable slider preserves FPS reduction", 13, ViewBudget.capDistance(14));
        expect("remote server distance wins", 7, ViewBudget.capDistance(7));
        expect("FPS only changes the effective value", 14, ViewBudget.base());
        ViewBudget.observeClientBase(16);
        expect("manual increase becomes heap base", 16, MemoryGovernor.baseDistance());
        expect("manual increase becomes effective", 16, ViewBudget.capDistance(16));
        ViewBudget.observeClientBase(5);
        expect("manual decrease updates both budgets", 5, MemoryGovernor.targetDistance());
        expect("manual decrease is honored", 5, ViewBudget.capDistance(5));

        // Particle budget.
        ParticleBudget.setMaxPerSecond(100);
        int allowed = 0;
        for (int i = 0; i < 250; i++) {
            if (ParticleBudget.allow()) {
                allowed++;
            }
        }
        expect("particles capped at the budget", 100, allowed);
        expect("dropped particles counted", 150L, ParticleBudget.dropped());
        ParticleBudget.setEnabled(false);
        expect("off allows everything", true, ParticleBudget.allow());
        ParticleBudget.setEnabled(true);

        // Profiles.
        expect("leve is small", 5, Profiles.byName("leve").renderDistance());
        expect("medio keeps 8 chunks", 8, Profiles.byName("medio").renderDistance());
        expect("pesado keeps 12 chunks", 12, Profiles.byName("pesado").renderDistance());
        expect("unknown name is null", null, Profiles.byName("nada"));
        expect("auto picks a preset", true, Profiles.auto() != null);

        System.out.println(failures == 0
                ? "PASS: budgets and profiles (" + checks + " checks)"
                : "FAIL: " + failures + " of " + checks + " checks");
        if (failures != 0) {
            System.exit(1);
        }
    }

    private static void slow(int seconds, double target) {
        for (int i = 0; i < seconds; i++) {
            ViewBudget.tick(1.0, 1000.0 / 30.0, target);
        }
    }

    private static void fast(int seconds, double target) {
        for (int i = 0; i < seconds; i++) {
            ViewBudget.tick(1.0, 1000.0 / 60.0, target);
        }
    }

    private static void expect(String what, Object expected, Object actual) {
        checks++;
        if (expected == null ? actual == null : expected.equals(actual)) {
            System.out.println("ok   " + what);
        } else {
            failures++;
            System.out.println("FAIL " + what + ": expected " + expected + ", got " + actual);
        }
    }
}
