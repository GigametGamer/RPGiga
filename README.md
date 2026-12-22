# RPGiga

Plugin de RPG para servidores **Paper 26.3+**: classes, habilidades, armas lendárias, chefes com modelo 3D, criaturas, biomas e um altar de evolução. Os jogadores entram com o Minecraft normal, sem instalar mods.

![Os chefes do RPGiga](resource-pack/previews/chefes.png)

## O que tem

- **5 classes** (Bardo, Cavaleiro, Assassino, Mago e Curandeiro), com níveis, bônus próprios e 4 habilidades cada, usadas direto da barra de itens.
- **5 chefes**, cada um dormindo na própria região do mundo, com relíquia e armas próprias.
- **10 armas lendárias**, que só mostram toda a força na mão da classe certa.
- **Barra de mana** em cima da fome.
- **Altar da Evolução**, um ritual animado que libera a habilidade suprema da classe.
- **7 criaturas, 12 blocos, 16 itens e 7 biomas** novos.
- **Bússolas** que apontam para a região de cada chefe.
- **`/rpg`**, um guia dentro do jogo com a descrição e as receitas de tudo.

![Criaturas](resource-pack/previews/mobs.png)

![Habilidades, bússolas, itens e blocos](resource-pack/previews/icones.png)

*As imagens são renderizações dos modelos e das texturas, não capturas do jogo.*

## Instalar

Precisa de Paper 26.3 ou mais recente e Java 25. Para ver os modelos 3D, instale também o ModelEngine R4; sem ele, chefes e criaturas aparecem como mobs comuns.

1. Faça backup do servidor e do mundo.
2. Coloque `RPGiga-2.0.0.jar` na pasta `plugins`.
3. Com o ModelEngine, copie os 11 arquivos de `blueprints` para `plugins/ModelEngine/blueprints`.
4. Ligue o servidor e reinicie **mais uma vez**: os biomas só valem a partir da segunda vez.
5. Libere a porta TCP `8163`, por onde os jogadores recebem o pacote de texturas.
6. Entre no jogo e digite `/rpg`.

## Compilar

```bash
gradle clean build
```

O JAR fica em `build/libs/RPGiga-2.0.0.jar`. O GitHub Actions também compila a cada push e guarda o JAR como artefato da execução.

## Comandos

- `/rpg` — abre o menu principal.
- `/rpg classe` — abre a seleção de classe.
- `/rpg status` — mostra classe, nível, XP e mana.
- `/rpg habilidades` — lista as habilidades e repõe os itens na barra.
- `/rpg habilidade <1 a 4>` — usa uma habilidade pelo número.
- `/rpg catalogo` — mostra todos os itens do mod.
- `/rpg boss list` — lista os chefes.
- `/rpg boss summon <dragao|ciclope|pirata|demonio|feiticeiro>` — invoca um chefe (OP).
- `/rpg boss compass <id>` — recebe uma bússola que aponta para o chefe.
- `/rpg evoluir` — mostra o que o Altar da Evolução pede para a sua classe.

## Configuração

O arquivo `plugins/RPGiga/config.yml` controla o limite de chefes por tipo, a arena temporária,
os modelos 3D, a barra de mana, a distância mínima dos chefes, as criaturas, os biomas e o envio do resource pack.

- O pack é servido na porta TCP `8163`, que precisa estar acessível aos jogadores.
- Com túnel (playit.gg, ngrok...), crie um túnel para essa porta e preencha `resource-pack.url-publica`.
- Copie os 11 arquivos de `blueprints` para `plugins/ModelEngine/blueprints`. O ModelEngine gratuito lê no máximo 12 modelos, um deles interno: não cabe mais nenhum, e um arquivo a mais desliga os modelos de todos.
- Os biomas vêm em um datapack que o plugin instala em `<mundo>/datapacks/rpgiga`. Ele só vale depois de reiniciar o servidor mais uma vez.

## Chefes e relíquias

| Chefe | Relíquia | Classe |
|---|---|---|
| Dragão | Coração Dracônico | Mago |
| Ciclope | Olho do Ciclope | Cavaleiro |
| Capitão Pirata | Gancho do Capitão | Assassino |
| Demônio | Chifre do Demônio | Bardo |
| Feiticeiro Antigo | Runa Ancestral | Curandeiro |

### Regiões

O lugar de cada chefe é sorteado uma vez por mundo (`regioes.yml`), sempre a pelo menos 300 blocos do spawn.

| Chefe | Região |
|---|---|
| Dragão Ancião | Ilha central do End, no lugar do Ender Dragon |
| Ciclope | Ao lado de um templo da selva |
| Capitão Pirata | Praia com naufrágio ou tesouro enterrado |
| Demônio Mental | Nether |
| Feiticeiro Antigo | Dentro de uma mansão da floresta |

- O chefe dorme até alguém chegar a 35 blocos ou acertá-lo de longe.
- Com todos a 200 blocos ou mais, ele volta para o lugar, dorme e recupera 0,5% da vida a cada 10 segundos.
- Derrotado, não volta sozinho: a receita do ovo dele aparece na bancada de quem estava na luta. O ovo invoca o chefe onde você estiver.
- O Capitão Pirata chama Marujos Esqueléticos.
- Derrotar o Dragão Ancião abre o portal do End e as passagens para as ilhas. O ritual dos cristais também o chama de volta.

## Altar da Evolução

Coloque o altar com o **Núcleo da Evolução** no centro e cinco pedestais a até 5 blocos, cada um com uma oferenda. Depois clique no altar.

| Classe | Oferendas |
|---|---|
| Mago | Coração Dracônico, Escama Dracônica, Cristal de Mana, Vara de Blaze, Poeira Arcana |
| Cavaleiro | Olho do Ciclope, Seiva Ancestral, Lingote Arcano, Bloco de Ferro, Pele Cinzenta |
| Assassino | Gancho do Capitão, Osso Amaldiçoado, Poeira Arcana, Pérola do Ender, Bloco de Ouro |
| Bardo | Chifre do Demônio, Brasa Infernal, Cristal de Mana, Lágrima de Ghast, Fragmento de Ametista |
| Curandeiro | Runa Ancestral, Poeira Arcana, Lingote Arcano, Maçã Dourada, Melancia Reluzente |

## Criaturas e biomas

| Criatura | Onde | Larga |
|---|---|---|
| Marujo Esquelético | Praias e Costa dos Naufrágios | Osso Amaldiçoado |
| Guardião de Musgo | Selvas e Selva Ancestral | Seiva Ancestral |
| Diabrete | Nether e Abismo Mental | Brasa Infernal |
| Aprendiz Sombrio | Floresta escura e Bosque Arcano | Poeira Arcana |
| Dragonete | Ilhas externas do End | Escama Dracônica |
| Lobo das Cinzas | Savana, deserto, Terras Cinzentas e Tundra de Cristal | Pele Cinzenta |
| Fungo Arcano | Bosque Arcano (pacífico) | Poeira Arcana |

Biomas e Minério de Mana só aparecem em áreas ainda não exploradas; o que já existe no mundo não é alterado.

## Habilidades

A classe é permanente, mas no modo criativo `/rpg classe` permite trocá-la, mantendo nível e evolução.

Cada classe tem três habilidades desde o início e uma suprema (★), liberada ao evoluir. Elas ficam em itens da barra: segure e use o botão direito.

**Bardo**
- Harmonia: Velocidade para você e regeneração aos aliados.
- Nota Cortante: Onda sonora que atravessa os inimigos à frente.
- Canção de Ninar: Deixa os inimigos próximos lentos e fracos.
- ★ Sinfonia Heroica: Força, velocidade e proteção para todo o grupo.

**Cavaleiro**
- Postura Guardiã: Resistência e corações extras por um tempo.
- Investida de Escudo: Avança empurrando quem estiver no caminho.
- Provocação: Monstros próximos passam a atacar você, que resiste.
- ★ Julgamento: Raios atingem todos os inimigos ao redor.

**Assassino**
- Passos Sombrios: Velocidade e invisibilidade por pouco tempo.
- Salto Sombrio: Aparece atrás do inimigo que está na mira.
- Adagas Venenosas: Leque de adagas que fere e envenena.
- ★ Execução: Golpe que dói mais em inimigos feridos.

**Mago**
- Chama Arcana: Dispara uma esfera mágica de fogo.
- Nova Glacial: Explosão de gelo que congela ao redor.
- Passo Arcano: Teleporta até 10 blocos para a frente.
- ★ Meteoro: Faz cair um meteoro onde você mira.

**Curandeiro**
- Pulso Vital: Cura você e os aliados próximos.
- Luz Sagrada: Raio que cura um aliado ou fere um inimigo.
- Purificação: Remove fogo e efeitos ruins do grupo.
- ★ Santuário: Área que cura o grupo e queima mortos-vivos.

## Armas lendárias

Cada chefe tem duas armas e pode derrubar uma delas ao morrer (`chance-de-arma` no `config.yml`).

| Chefe | Armas |
|---|---|
| Dragão | Espada do Dragão, Arco do Dragão |
| Ciclope | Clava do Ciclope, Martelo do Ciclope |
| Capitão Pirata | Sabre do Capitão, Pistola do Capitão |
| Demônio | Cajado do Demônio, Foice do Demônio |
| Feiticeiro Antigo | Cajado do Feiticeiro, Livro do Feiticeiro |

Cada arma tem uma classe dominante, a mesma vinculada ao chefe: Dragão → Mago, Ciclope → Cavaleiro, Pirata → Assassino, Demônio → Bardo, Feiticeiro → Curandeiro. Nas mãos das outras classes ela dá metade do dano e fica sem habilidade nem efeitos.

- `/rpg arma list` — lista armas e habilidades.
- `/rpg arma <id> [jogador]` — entrega uma arma (OP).

As texturas ficam em `src/main/resources/pack` e os modelos dos chefes em `blueprints`.

## Catálogo e aba do criativo

- `/rpg catalogo` — mostra todos os itens do mod; no criativo (ou como OP) basta clicar para pegar.
- `cliente-fabric` — mod opcional para o jogador (Fabric 26.3 + Fabric API) que põe os mesmos itens numa aba **RPGiga** do inventário criativo. Compile com `gradle build` dentro da pasta. A aba só aparece em servidores com o plugin.

## Observações

Os chefes e as criaturas usam entidades do próprio jogo como base. O projeto é novo e foi testado principalmente em um servidor de teste automatizado: experimente antes em uma cópia do seu servidor.
