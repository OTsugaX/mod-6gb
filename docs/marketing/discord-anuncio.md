# THE JANITOR — anúncio para Discord (PT-BR)

> Formato: 1 mensagem (~1.300 chars, cabe no limite do Discord).
> Publicar como embed/card do canal #anúncios.

---

🧹 **THE JANITOR** — em breve no Modrinth e no CurseForge

Seu modpack de centenas de mods, num PC de 8 GB. Você entra numa briga com 10 mobs e o FPS despenca pra 24. A base fica pela metade.

**O The Janitor observa o jogo em tempo real e corta o que ninguém está olhando:** entidades fora de vista, partículas em excesso, chunks que ninguém carrega. Quando o jogo folga, ele devolve tudo.

⚙️ **Como**
• Raio de varredura dinâmico, guiado pelo frame time
• Governador de memória que lê o heap e as pausas de coleta de lixo
• Perfis de um clique: leve, médio, pesado e auto
• Núcleo de matemática em Rust, com fallback em Java

🧪 **Do nosso banco de testes** (8 GB de RAM, 6 GB alocados ao jogo, GPU integrada, modpack Infinity Legacy II — Single Player):
• Combate: 24 fps → **63 a 78 fps estáveis**
• Heap do servidor: 90% → 47% de pressão
• Tick do servidor: 2 a 3ms de 50ms

🤝 Feito para trabalhar em cima de Sodium, ModernFix e FerriteCore. Eles aceleram o desenho; o Janitor governa o resto.

🟢 Open source (MIT). Código, benchmarks e site: no lançamento.

**Coming soon.** Sem data: entra quando as provas fecharem.

---
# 🌐 Mensagem de estreia do site (post leve, junto com o link)

🌐 O zelador ganhou casa!

O preview do site do **The Janitor** está no ar: painel do jogo ao vivo, números do banco de testes (24 → 78 fps no combate), as perguntas que você ia fazer no FAQ e o roadmap completo — com spoilers da parte que ninguém viu ainda.

🧹 It cleans what you can't see.
👉 https://otsugax.github.io/the-janitor-site/

*Open source (MIT) · Em breve no Modrinth e no CurseForge*

**Versão ultra-curta** (para reagir/comentar no post principal):

🌐 Site de preview no ar: painel ao vivo, bench e os spoilers do futuro → https://otsugax.github.io/the-janitor-site/

---
*Versão EN (para canais globais):*

🧹 **THE JANITOR** — coming soon on Modrinth and CurseForge

Your 500-mod pack on an 8 GB PC. Ten zombies in and your FPS drops to 24. You quit before the base is done.

**The Janitor watches the game in real time and sweeps what nobody is looking at:** off-screen entities, excess particles, chunks nobody loads. When the game gets room, it gives everything back.

⚙️ **How**
• Dynamic sweep radius driven by frame time
• A memory governor reading heap pressure and GC pauses
• One-click profiles: light, medium, heavy, auto
• A Rust math core with a Java fallback

🧪 **From our test bench** (8 GB RAM, 6 GB allocated to the game, integrated GPU, Infinity Legacy II — Single Player pack):
• Combat: 24 fps → **63-78 fps steady**
• Server heap: 90% → 47% pressure
• Server tick: 2-3ms of 50ms

🤝 Built to run on top of Sodium, ModernFix and FerriteCore. They speed up the drawing; the Janitor governs the rest.

🟢 Open source (MIT). Code, benchmarks and site: at launch.

**Coming soon.** No date: it ships when the proofs close.
