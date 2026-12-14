# Raças: Evolução — roteiro rápido

RPG de ação **3D de mundo aberto** para Android (câmera em 3ª pessoa, joystick + botões; arraste à direita para girar a câmera). Escolha uma raça, mate monstros, suba de nível, evolua de V1 a V4 e desperte o poder final. Inspiração: Blox Fruits / Minecraft / One Piece.

## O que tem no jogo
- **7 raças:** Humano, Avareza, Diamante, Tritão, Anjo, Cyborgue, Demônio (cada uma com stats, passiva e 4 skills).
- **Evolução V1 → V4:** exige nível, abates, chefes e ouro (tabela em `Evolution.java`). Cada estágio aumenta stats e fortalece as passivas.
- **Skills Z X C V:** projétil (V1), área (V1), investida (V2), buff/cura (V3). A partir do V3 o projétil sai em 3 direções.
- **Despertar V4 (botão D):** barra enche ao causar dano; 15 s com ataque x2, mais velocidade e recarga dobrada.
- **3 mundos** (`Worlds.java`): Ilha Esmeralda, Reino Gelado (Nv 40), Terras Rubras (Nv 75). Cada um tem 5 zonas, paleta, vegetação, inimigos e chefes próprios. Portais a 35 m do início: azul/direita avança, verde/esquerda volta.
- **Pulo** (botão PULO) e **dia/noite** acelerado (24 h = 10 min, começa na hora do celular).
- **NPCs** na vila: Aldeão (missão de 15 abates), Mercadora (cura por ouro), Guarda (explica portais), Anciã (bônus de ataque). Botão FALAR aparece perto deles. **Animais** pacíficos: cervo, coelho, raposa.
- **Mundo:** 5 zonas em anéis, inimigos por nível, chefe a cada 20 abates na zona.
- **Progressão:** nível máx. 100, ouro, trocar de raça (2000 ouro, volta ao V1), morte perde 10% do ouro, save automático.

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
- **Clima real:** `Weather.java` consulta a API gratuita Open-Meteo (sem chave) e liga chuva/neblina/nuvens; também lê temperatura e vento (mostrados no HUD; o vento move as nuvens). Sem internet, fica céu limpo.
- **Assets baixados (Kenney Starter Kit 3D Platformer, licença MIT/CC0, em `app/src/main/assets/`):** personagem (Aldeão e Guarda), nuvens, grama, moedas, bandeiras dos portais e ilhas flutuantes, lidos de `.glb` por `Glb.java` (a textura vira cor de vértice). Árvores, rochas, NPCs humanos e animais continuam procedurais.
- **Relevo:** ruído em crista + micro-relevo, mais alto no Reino Gelado e nas Terras Rubras. Vegetação: pinheiros, árvores, vidoeiros, palmeiras, arbustos, flores, grama, cactos, árvores mortas, cristais, espetos vulcânicos.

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
- [x] Fase 2: mundos, pulo, NPCs, animais, portais, dia/noite, assets Kenney
- [ ] Ideias futuras: Vulkan, mais assets (só GitHub é acessível no ambiente de build), sombras, sons, loja

## Créditos de assets (todos CC0 / livres)
- **Polygonal Mind** (CC0): árvores, palmeiras, arbustos, rochas, ruínas, taverna, cervo, porco, cavalo, coruja, pássaro, borboleta, dragão, robô, cristais, ilhas flutuantes e montanhas — repo `ToxSam/cc0-models-Polygonal-Mind`. Convertidos para `app/src/main/assets/rmb/*.rmb` por `tools/convert_glb.py` (textura vira cor de vértice). Licença em `LICENSE-CC0-PolygonalMind.txt`.
- **Kenney Starter Kit 3D Platformer** (MIT): personagem, nuvem, grama, moeda, bandeira, plataforma (`assets/models/*.glb`).
- Pesquisados: `ToxSam/open-source-3D-assets` (só um catálogo de links), `madjin/awesome-cc0` (lista de links), `SkywolfGameStudios/CC0Tree` (modelos em FBX, ainda não convertidos; só 3 árvores e armas).
- **Câmera:** arraste à direita para girar e inclinar (cima/baixo); botão VISÃO alterna Perto / Médio / Longe / 1ª pessoa.

## Fase 4 — modelos texturizados (RMB2)

- **Pipeline de assets**: `tools/convert2.py` (GLB/VRM → RMB2, com UV, texturas e quadros de animação pré-calculados), `tools/build_scenery.py` (cenário CC0 Polygonal Mind), `tools/build_humans.py` (humanos MakeHuman/MPFB2 CC0), `tools/check_rmb2.py` (validação). Formato documentado no docstring de `convert2.py`.
- **Renderização**: `Rmb2.java` carrega `assets/rmb2/*.rmb` (VAO por quadro, texturas com mipmap); `Renderer3D` tem um programa texturizado (recorte alfa, vento na vegetação, tinta de folhagem por mundo). Se um modelo RMB2 faltar, cai para o RMB1 antigo ou para o desenho procedural.
- **Personagens**: 7 raças (`char_race0..6`) e 4 NPCs (`char_npc_*`) com quadros de parado, andar, ataque e pulo.
- **Créditos**: Polygonal Mind (CC0), MakeHuman/MPFB2 (CC0), Kenney (MIT). Ver `app/src/main/assets/rmb2/CREDITS*.txt`.
- **Limites**: nunca testado em aparelho real; não é fotorrealista; OpenGL ES 3 (não Vulkan).
