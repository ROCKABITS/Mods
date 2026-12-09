# Realm Gym — Forge 1.20.1

Port independente do **Realm Gym 0.7.4 Beta** para **Minecraft 1.20.1, Forge 47.4.0+ e Java 17**. Inclui as oito máquinas, montagem física, animações, minijogos com HUD discreto, progressão permanente, perfil RPG, planos de treino, histórico e painéis de recordes.

[Distribuições do Realm Gym](../mod-pronto) · Versão anterior 0.7.3 (seis máquinas) · [JAR](../mod-pronto/realm-gym-0.7.3-forge-1.20.1.jar) · [ZIP](../mod-pronto/realm-gym-0.7.3-forge-1.20.1.zip) · [Validação](VALIDACAO.md) · [Galeria](../media/realm-gym/0.7.3-forge-1.20.1/README.md) · [CurseForge](CURSEFORGE.md)

**Supino a dois.** Clica com o botão direito num banco ocupado para ser spotter. O atleta pede ajuda com **W** quando vê o aviso, e o spotter segura a barra com **Espaço**. **Shift** sai do posto. [Changelog 0.7.2](../realm-gym/CHANGELOG.md#072--bench-press-spotter).

**New in 0.7.1:** choose real-time or Minecraft-day physical condition with `/gym conditioning days real 7` or `/gym conditioning days minecraft 7`. Commands save and apply immediately. [Clock configuration guide](../realm-gym/CONDITIONING.md).

## Instalação

Instala o JAR da edição Forge 1.20.1 na pasta `mods` do servidor e de todos os clientes, com **Forge 47.4.0 ou superior da série 47**. Não exige outros mods Realm nem bibliotecas de animação. Usa apenas um JAR do Realm Gym/Realm Fitness por instalação.

A edição [1.21.1/NeoForge](../realm-gym/README.md) continua disponível separadamente. Este port não converte mundos de Minecraft 1.21.1 para 1.20.1.

## Jogar

1. Fabrica as máquinas, o painel de recordes e o cartão de atleta. `/gym equipment` entrega o equipamento a operadores.
2. Usa **K**, o cartão ou `/gym` para abrir o perfil, consultar atributos e recordes ou criar um plano de treino.
3. **Botão direito na máquina:** monta e inicia o minijogo, sem menu intermédio. Usa a próxima série do plano ativo ou uma série livre de oito repetições. Requer Sobrevivência e uma máquina intacta próxima.
4. **Agachar + botão direito antes de entrar:** aumenta a carga dentro do limite desbloqueado. O leg press aumenta 10 kg por passo, o supino, os agachamentos e a polia aumentam 5 kg e as restantes máquinas aumentam um nível de resistência. A carga volta ao mínimo ao chegar ao limite.
5. **SHIFT durante o treino:** sai e cancela a série incompleta. **F5** muda a perspetiva.

| Máquina | Minijogo | Bónus máximo por defeito |
| --- | --- | --- |
| Supino | Tocar repetidamente em Espaço para vencer a pressão. Segurar não levanta. | +10% dano corpo a corpo |
| Passadeira | Alternar A/D para manter ritmo e fôlego. | +8% velocidade de movimento |
| Saco de boxe | M1/M2 no centro do marcador móvel; acertos perfeitos prolongam a sequência. | +8% velocidade de ataque |
| Elevações | Espaço para subir, largar para descer; A/D para equilibrar a pega. | 20% menos dano de queda |
| Remo | W para carregar, largar na zona verde e S para recuperar. | +15% velocidade de natação |
| Agachamentos | W para descer, largar para pausar e S para subir. | Até +15% altura de salto |
| Leg press | A/D para equilibrar a pressão das pernas, depois larga ambas as teclas para regressar. | Partilha o bónus dos agachamentos |
| Tríceps na polia | Segura Espaço, clica M1/M2 na zona verde, mantém a contração e larga Espaço para regressar. | Partilha o bónus do supino |

Cada atributo tem 20 níveis permanentes. Cargas baixas tornam-se mais fáceis com a evolução; cargas elevadas e fadiga continuam a exigir mais. Supino/agachamentos vão de 20 a 120 kg, em passos de 5 kg. O leg press vai de 40 a 240 kg e a polia de 5 a 55 kg. As restantes máquinas usam resistência de 1 a 6.

Por defeito, o objetivo diário pede seis séries válidas de pelo menos oito repetições previstas e três atributos diferentes. O limite é 240 XP/dia, incluindo até 30 XP de bónus diário. A renovação é à meia-noite UTC e os níveis não expiram por faltar. Séries incompletas não dão prémios. O servidor calcula os resultados a partir dos controlos, sem aceitar pontuações enviadas pelo cliente.

As máquinas reservam três blocos de altura e uma base de 2 × 3 blocos (supino, passadeira, remo e leg press) ou 2 × 2 (boxe, elevações, agachamentos e polia). Quebrar qualquer peça desmonta a máquina com um único drop em Sobrevivência; em Criativo não deixa itens.

## Dados e configuração

Mantêm-se o identificador `realmfitness`, `data/realm_fitness.dat`, `config/realm-fitness.json` e o alias `/fitness`. O plano ativo, cargas escolhidas, níveis e recordes são guardados no mundo. O painel permite comparar recordes do servidor ou da zona de ginásio. `/gym reload` recarrega a configuração para operadores.

As regras completas de planos, fadiga, limites e classificações são partilhadas com a edição NeoForge; consulta o [guia de jogo](../realm-gym/README.md). Nesta edição, o salto usa um atributo próprio sincronizado e o evento de salto do Forge, preservando a progressão sem acumular modificadores. Compatibilidade com mods externos de stats/movimento depende dos modificadores desses mods.

## Desenvolvimento

O Gradle usa as regras, os testes, a geometria e os recursos das oito máquinas de `realm-gym`. O port mantém os adaptadores Forge e converte os recursos e as conveniências de Java para Minecraft 1.20.1 e Java 17. A pasta `shared` conserva a antiga base de seis máquinas como referência histórica.

```sh
cd realm-gym-forge-1.20.1
./gradlew --no-daemon build
./gradlew --no-daemon runGameTestServer
./gradlew --no-daemon -PfitnessVisualTests runClient
```

O último comando exige um ambiente gráfico e executa uma sessão de QA controlada, incluindo oito séries reais e reabertura do mundo. O [workflow](../.github/workflows/build-realm-gym-forge.yml) repete a validação com Java 17 e publica o JAR reobfuscado em `mod-pronto` apenas quando todas as verificações passam.
