# RPGiga

Plugin RPG para servidores **Paper 26.4.1+**, feito para Java 25.

## Recursos implementados

- Cinco classes: Bardo, Cavaleiro, Assassino, Mago e Curandeiro.
- Menu para escolher a classe.
- Atributos de combate e bônus passivos por classe.
- XP por derrotar criaturas e níveis persistidos.
- Mana regenerável e habilidade ativa por classe, com recarga.
- Cinco chefes especiais, cada um com uma relíquia própria.
- Bússola rastreadora individual para o chefe escolhido.
- Evolução de classe ao entregar a relíquia correspondente.
- Dados salvos em `plugins/RPGiga/players.yml`.

## Requisitos

- Paper 26.4.1 ou mais recente.
- Java 25.
- Gradle 9.2.1 ou compatível.

## Compilar

```bash
gradle clean build
```

O JAR fica em `build/libs/RPGiga-1.0.0.jar`. O GitHub Actions também compila automaticamente a cada push e disponibiliza o JAR como artefato da execução.

## Instalar

1. Faça backup do servidor/mundo.
2. Coloque `RPGiga-1.0.0.jar` na pasta `plugins`.
3. Reinicie o Paper.
4. Digite `/rpg` para abrir o menu.

## Comandos

- `/rpg` — abre o menu principal.
- `/rpg classe` — abre a seleção de classe.
- `/rpg status` — mostra classe, nível, XP e mana.
- `/rpg habilidade` — ativa a habilidade da classe.
- `/rpg boss list` — lista os chefes.
- `/rpg boss summon <dragao|ciclope|pirata|demonio|feiticeiro>` — invoca um chefe (OP).
- `/rpg boss compass <id>` — recebe uma bússola que aponta para o chefe.
- `/rpg evoluir` — consome a relíquia da classe e desbloqueia sua evolução.

## Chefes e relíquias

| Chefe | Relíquia | Classe |
|---|---|---|
| Dragão | Coração Dracônico | Mago |
| Ciclope | Olho do Ciclope | Cavaleiro |
| Capitão Pirata | Gancho do Capitão | Assassino |
| Demônio | Chifre do Demônio | Bardo |
| Feiticeiro Antigo | Runa Ancestral | Curandeiro |

As relíquias são itens especiais. A evolução é vinculada à classe correspondente.

## Observações

O plugin usa entidades vanilla com identificação própria para representar os chefes, evitando exigir mods dos jogadores. Teste primeiro em uma cópia do servidor: esta é a primeira versão funcional do projeto e ainda precisa de testes no seu mundo e configuração específicos.
