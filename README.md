# Raças: Evolução — roteiro rápido

RPG de ação 2D para Android (visão de cima, joystick + botões). Escolha uma raça, mate monstros, suba de nível, evolua de V1 a V4 e desperte o poder final. Inspiração: Blox Fruits / Minecraft / One Piece.

## O que tem no jogo
- **7 raças:** Humano, Avareza, Diamante, Tritão, Anjo, Cyborgue, Demônio (cada uma com stats, passiva e 4 skills).
- **Evolução V1 → V4:** exige nível, abates, chefes e ouro (tabela em `Evolution.java`). Cada estágio aumenta stats e fortalece as passivas.
- **Skills Z X C V:** projétil (V1), área (V1), investida (V2), buff/cura (V3). A partir do V3 o projétil sai em 3 direções.
- **Despertar V4 (botão D):** barra enche ao causar dano; 15 s com ataque x2, mais velocidade e recarga dobrada.
- **Mundo:** 5 zonas em anéis (Planície, Floresta, Deserto, Vulcão, Abismo), inimigos por nível, chefe a cada 20 abates na zona.
- **Progressão:** nível máx. 50, ouro, trocar de raça (2000 ouro, volta ao V1), morte perde 10% do ouro, save automático.

## Raças em uma linha
| Raça | Passiva |
|---|---|
| Humano | +15% XP |
| Avareza | +50% ouro; ataque cresce com o ouro |
| Diamante | -20% dano recebido; reflete 15% |
| Tritão | regenera 1% da vida/s |
| Anjo | +30% cura; muito veloz |
| Cyborgue | +10% crítico |
| Demônio | rouba 8% do dano como vida |

(Passivas ficam mais fortes a cada estágio: x1, x1.5, x2, x2.5.)

## Estrutura
- `app/src/main/java/com/racas/evolucao/game/` — regras do jogo (Java puro, sem Android): `GameState`, `Race`, `Skill`, `Evolution`, `Player`, `Enemy`, `Zones`...
- `app/src/main/java/com/racas/evolucao/` — `MainActivity`, `GameView` (tela/toque/HUD, Java) e `Fmt.kt` (Kotlin).
- `app/src/main/cpp/` — cálculo de dano: `rng.c` (C) + `racas.cpp` (C++/JNI). Se a lib nativa não carregar, `Native.java` usa a versão Java idêntica.
- `tools/` — testes sem Android (`run_tests.sh`): compara Java x nativo e simula um bot jogando as 7 raças.

## Como gerar o APK
- **Nuvem (sem instalar nada):** suba a pasta para um repositório no GitHub; o workflow `.github/workflows/build-apk.yml` gera `app-debug.apk` em *Actions → Artifacts*.
- **Android Studio:** abra a pasta, *Build → Build APK(s)*. Precisa de SDK 34, NDK 26.1 e CMake 3.22.1.
- **Terminal:** com SDK/NDK instalados, `gradle assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`.

## Status
- [x] Regras, raças, skills, evolução, chefes, save
- [x] Camada Android (tela, toque, HUD, menus)
- [x] Testes da lógica e da ponte nativa
- [ ] Build real do APK (precisa de Android SDK; não existe no ambiente onde o projeto foi escrito)
- [ ] Ideias futuras: sons, sprites, mais zonas, missões, loja
