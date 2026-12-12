# Contrato entre as frentes (assets / renderizador / jogabilidade)

## Modelos (assets/rmb2/*.rmb + texturas <nome>_<i>.jpg|png) — formato RMB2, ver tools/convert2.py
Nomes por prefixo (o renderizador descobre tudo listando `assets/rmb2`; `assets/rmb2/INDEX.txt` tem uma linha por
modelo: `nome frames altura_m largura_m profundidade_m`):
- `char_race0..char_race6` jogador (ordem de Race.ALL), `char_npc_aldeao|mercador|guarda|ancia` NPCs. Rigados, 13 quadros.
- `fauna_*` animais (deer, pig, horse, bird, owl, lion, butterfly...), estáticos (1 quadro) ou animados.
- `veg_*` vegetação (tree*, bush*, grass*, flower*, palm*, pine*), `rock_*`, `crystal_*`, `prop_*` (tavern, barrel, cart, lamp, sign, ruins, column, statue, fountain, fence, arc...), `mount_*`, `isle_*`, `boss_dragon`, `robot`.
- Quadros de personagem: 0 parado; 1..6 andar (ciclo); 7..10 ataque; 11 magia; 12 pulo. Frente do modelo = +x local.
- Altura/largura/profundidade do INDEX são em metros no tamanho original; o mesh em si tem altura 1 (escala = altura desejada).

## Jogabilidade -> renderizador (campos públicos lidos pelo Renderer3D, sempre sob `hud.lock`)
- `GameView`: `camYaw`, `camPitch` (já suavizados), `viewMode` (0..3, 3 = 1ª pessoa), `VIEW_D[]`, `settings` (ver abaixo).
- `Player`: `visYaw` (rad, suavizado, mesmo sentido de atan2(-faceY, faceX)), `anim` (0 parado,1 andar,2 correr,3 ataque,4 magia,5 pulo), `animT` (segundos no estado atual), `moveAmt` (0..1, módulo da velocidade/velocidade máxima), `jumpY`.
- `GameState`: `Enemy target` (alvo travado/mais próximo hostil, ou null), `float timeOfDay` já existe como `hour`.
- `Enemy`: `hitFlash` (s restantes de brilho ao ser atingido), `dying` (s restantes de animação de morte, 0 = vivo).
- `Npc`: `type`, `x,y,tx,ty` como hoje.

## Regras
- Nenhum agente faz `git commit`/`push`; só edita os próprios arquivos. O coordenador integra, compila no CI e publica.
- Sem rede no shell (só GitHub via add_repo/clone já feitos). Python sempre com `-I`.
- Documente o código (Javadoc em português) e anote no README só a sua seção.
