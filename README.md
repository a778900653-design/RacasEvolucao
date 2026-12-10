# Raças: Evolução — roteiro rápido

RPG de ação **3D de mundo aberto** para Android (câmera em 3ª pessoa, joystick + botões; arraste à direita para girar a câmera). Escolha uma raça, mate monstros, suba de nível, evolua de V1 a V4 e desperte o poder final. Inspiração: Blox Fruits / Minecraft / One Piece.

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

## 3D e APIs
- **Renderizador:** OpenGL ES 3 em Java (`Renderer3D.java`): terreno procedural (`Terrain.java`), céu com sol/lua/estrelas/nuvens, água, neblina, árvores/rochas/cactos instanciados, personagens e inimigos montados em código. *Vulkan não foi usado nesta versão* (menos código, teste só pelo GitHub).
- **Escala:** 1 unidade de jogo = 0,05 m; cada zona tem 150 m de raio; mundo com 750 m de raio.
- **Clima real:** `Weather.java` consulta a API gratuita Open-Meteo (sem chave) e liga chuva/neblina/nuvens; a hora do dia vem do relógio do celular. Sem internet, fica céu limpo.
- **Sem assets baixados:** os modelos são gerados em código.

## Estrutura
- `app/src/main/java/com/racas/evolucao/game/` — regras do jogo (Java puro, sem Android): `GameState`, `Race`, `Skill`, `Evolution`, `Player`, `Enemy`, `Zones`...
- `app/src/main/java/com/racas/evolucao/` — `MainActivity`, `GameView` (tela/toque/HUD, Java) e `Fmt.kt` (Kotlin).
- `app/src/main/cpp/` — cálculo de dano: `rng.c` (C) + `racas.cpp` (C++/JNI). Se a lib nativa não carregar, `Native.java` usa a versão Java idêntica.
- `tools/` — testes sem Android (`run_tests.sh`): compara Java x nativo e simula um bot jogando as 7 raças.

## Como gerar o APK
- **Nuvem (sem instalar nada):** a cada push o workflow `.github/workflows/build-apk.yml` compila e publica o APK em *Releases* (link direto) e em *Actions → Artifacts*.
- **Android Studio:** abra a pasta, *Build → Build APK(s)*. Precisa de SDK 34, NDK 26.1 e CMake 3.22.1.
- **Terminal:** com SDK/NDK instalados, `gradle assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`.

## Status
- [x] Regras, raças, skills, evolução, chefes, save
- [x] Camada Android (tela, toque, HUD, menus)
- [x] Testes da lógica e da ponte nativa
- [x] Build do APK no GitHub Actions
- [ ] 3D testado em aparelho real (escrito sem poder rodar a tela)
- [ ] Ideias futuras: Vulkan, modelos baixados (glTF), sombras, sons, missões, loja
