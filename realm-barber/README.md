# Realm Barber 0.5.0

Mod de barbearia para Minecraft Java 1.21.1 e NeoForge 21.1.256. Um jogador trabalha no cabelo 3D de outro, madeixa a madeixa. O cliente acompanha o corte ao espelho e confirma o pagamento quando estiver satisfeito.

[Descarregar o JAR](../mod-pronto/realm-barber-0.5.0-neoforge-1.21.1.jar) · [ZIP](../mod-pronto/realm-barber-0.5.0-neoforge-1.21.1.zip) · [Changelog](CHANGELOG.md) · [Ferramentas 3D para Blockbench](../media/realm-barber/tools/README.md)

![Corte com a máquina na cabeça de treino, dentro do mundo](../media/realm-barber/0.2.0/corte.jpg)

[Ver a cadeira no jogo](../media/realm-barber/0.2.0/cadeira.jpg)

## Biblioteca de cortes

![Os cinco cortes prontos do Realm Barber de frente e a três quartos: Clássico, Rapado à máquina, Degradé, Bob ondulado e Caracóis compridos](../media/realm-barber/0.3.2/cortes-prontos.png)

Abre a biblioteca no **espelho de mão** ou no editor de cortes.

- Em **Cortes prontos**, podes rodar a pré-visualização e escolher um Clássico, Rapado à máquina, Degradé, Bob ondulado ou Caracóis compridos.
- Em **Cortes guardados**, dá um nome ao corte atual e guarda-o. Usa **Copiar código** para exportar um código portátil de um corte. A biblioteca tem espaço para 24 cortes por jogador.
- Em **Introduzir código**, cola o código portátil de qualquer mundo ou servidor com uma versão compatível. Podes guardar uma cópia, equipar o corte diretamente no espelho ou aplicá-lo ao rascunho no editor.

O código portátil inclui o nome e os detalhes do corte. Pode ser usado offline, mesmo depois de o corte ser removido da biblioteca de origem. As chaves de 12 caracteres continuam a funcionar no mundo onde foram criadas. Para levar um corte antigo para outro mundo, copia o código a partir da biblioteca de origem.

A máquina de cortar e o trimmer têm um som de motor em vazio enquanto estão selecionados durante o corte. As gravações de contacto tocam apenas quando uma passada altera o cabelo. A tesoura e a navalha têm o seu próprio som de corte. [Créditos de áudio](src/main/resources/assets/realmbarber/sound-credits.txt)

## Experimentar sozinho

1. Instala o JAR em `mods`. Em multijogador, instala a mesma versão no servidor e nos clientes.
2. Em sobrevivência, fabrica as ferramentas na bancada. No criativo, pega nelas no separador **Realm Barber** ou usa `/barber kit` com permissões de operador. A vista de corte mostra apenas as ferramentas que tens no inventário ou na mão secundária. Para cortar diretamente no mundo, coloca as ferramentas na barra rápida.
3. Coloca a cabeça de treino no chão ou sobre uma bancada. O modelo inicial é o Steve. **Shift + botão direito** abre a lista com o Steve, a tua skin e os jogadores online. Escolher um modelo começa a prática. Um clique direito normal começa logo com a skin atual.
4. Na vista de corte, escolhe a ferramenta na barra em baixo e arrasta o rato diretamente sobre a cabeça. O botão ao lado das ferramentas abre as larguras de 1, 3 e 5 px, além dos pentes da máquina ou da paleta do pincel. **B** também muda a largura. Cada ferramenta conserva o tamanho escolhido durante a visita. O pente de encaixe da máquina define o comprimento e a largura define a área de cada passagem. Arrasta com o botão direito ou usa as setas para rodares a cabeça, até por baixo do queixo. **Esc** volta ao mundo para andares à volta do modelo. **G** alterna entre o mundo e a vista de corte durante a visita.
5. Clica em **Terminar** ou carrega em **Enter** para guardar ou em **Backspace** para cancelar. A cabeça conserva o penteado e a skin ao ser recolhida. Treinar na aparência de alguém só altera a cabeça de treino.

## Ferramentas e controlos

| Ferramenta | Como usar |
| --- | --- |
| Máquina de corte | Mantém o botão esquerdo premido e passa sobre o cabelo. A nº 0 deixa cabelo rente. Os pentes nº 1, 2 e 3 deixam comprimentos crescentes. Usa o botão direito com um pente de encaixe na mão para o montar na máquina, ou clica com o botão direito com a máquina para percorrer os pentes disponíveis. |
| Máquina de contornos (trimmer) | Mantém o botão esquerdo premido e desenha com a mira. O botão direito muda a largura do traço entre 1, 3 e 5 píxeis de detalhe. O modo de molde usa o padrão de estandarte de Creeper. |
| Navalhete | Passa sobre a zona para a rapar até à skin. |
| Pente e tesoura | Toca numa madeixa com o pente para a levantar. Com a tesoura na mão, um clique apara as pontas. Podes levar o pente na mão secundária e usar o botão direito com a tesoura para levantar a madeixa. |
| Pincel | O botão direito percorre as 16 cores visíveis na paleta. Pinta com o botão esquerdo e usa **V** para escolher entre a madeixa inteira e as pontas. |
| Tónico de crescimento | Carrega em **V** para alternar entre **Comprimento** e **Volume**. Mantém o botão esquerdo premido sobre a zona. **Comprimento** alonga as madeixas ou faz crescer barba em pele lisa. **Volume** levanta o topo e dá corpo aos lados do cabelo. Para baixar o volume, apara a parte levantada com a tesoura. Larga o botão para enquadrar o resultado. |

No corte dentro do mundo, **Shift + roda** percorre as cores, larguras ou pentes nos dois sentidos. A roda sozinha muda de item na barra rápida. **Ctrl+Z** desfaz a última passagem. **V** alterna o modo da ferramenta. **T** muda a textura com um pente no inventário. **H** mostra os controlos. Podes reatribuir as teclas da barbearia nas opções do Minecraft.

Carrega em **M** ou usa o botão **Espelho** na vista de corte para repetir as passadas no lado oposto da cabeça. O estado mantém-se quando mudas de vista durante o corte. **Ctrl+Z** desfaz os dois lados da passagem de uma vez.

Com um **pente** no inventário, seleciona-o na vista de corte e abre os ajustes ao lado das ferramentas. Escolhe o tipo de cabelo **Liso**, **Ondulado**, **Encaracolado** ou **Crespo**. Para fazer **Locs**, **Tranças** ou **Twists**, escolhe a forma e a grossura e passa o pente pela zona. O modo **Soltar** volta a deixar as madeixas soltas. Se o cabelo estiver muito curto, usa o tónico primeiro. As madeixas estilizadas podem ser aparadas, pintadas, guardadas e partilhadas por código.

## Atender outro jogador

O cliente senta-se na cadeira com o botão direito. O barbeiro clica no cliente ou na cadeira ocupada para propor um preço.

- **Carteira (€)** é a opção inicial quando o Realm Origins está instalado. Escreve o valor em euros, por exemplo **12,50**. Para cobrar pela carteira, os dois jogadores precisam de ter personagem criada.
- **Esmeraldas** permite cobrar entre 0 e 64 esmeraldas. Para mudar de moeda, clica no botão ao lado do preço. Quando jogas só com o Realm Barber, introduz diretamente o número de esmeraldas.

O cliente vê a moeda e o preço no convite, escreve o pedido e aceita a visita.

O cliente vê o progresso ao vivo e pode rodar a sua vista. Ao terminar, pode segurar **Espaço** para comparar com o original. Se aprovar, o servidor transfere o valor combinado para o barbeiro e guarda o novo penteado. Se faltar saldo, o cliente pode tentar novamente ou cancelar. As moedas e notas físicas do Realm Origins podem ser depositadas na carteira antes do corte. Recusar, sair da cadeira ou desligar antes da aprovação cancela a visita. As alterações aceites ficam visíveis aos restantes jogadores. O **espelho de mão** permite voltar a ver o resultado. Um capacete cobre o cabelo enquanto estiver equipado.

### Cortar em dupla

Durante o corte, um segundo barbeiro pode agachar-se e clicar na cadeira com a mão vazia para pedir para ajudar. O barbeiro principal usa **Aceitar ajuda** na vista de corte. Ambos trabalham no mesmo rascunho com as ferramentas que trazem. **Ctrl+Z** desfaz a última alteração da dupla. O principal envia o resultado e o cliente aprova uma vez. O preço total é dividido ao meio em euros ou esmeraldas. Se sobrar um cêntimo ou uma esmeralda, fica para o principal. Ambos os barbeiros devem ficar junto à cadeira até à aprovação.

### Limpar as aparas

As aparas ficam na capa e no chão à volta da cadeira. Depois do corte, agacha-te e clica na cadeira com a mão vazia para sacudir a capa. Fabrica a **vassoura de barbeiro** com paus e trigo e usa-a no chão junto à cadeira para varreres as aparas.

O cabelo do mod é uma camada 3D sobre a skin. Ao rapar uma zona, ficam visíveis os pixels originais da skin nessa zona.

O cabelo comprido, as locs, as tranças e os twists balançam quando o jogador se desloca ou vira a cabeça. As madeixas grossas mexem-se menos do que as finas.

O corte equipado cresce um nível por cada dia completo no relógio do mundo. As zonas rapadas no couro cabeludo voltam a crescer e as riscas feitas com o trimmer preenchem-se. O crescimento natural tem um limite. Para alongar mais o cabelo, usa o tónico. Se o servidor continuar a passar dias enquanto estás fora, o crescimento aparece quando voltares a entrar. Os cortes da biblioteca e as cabeças de treino conservam o comprimento. Aprovar ou equipar de novo um corte reinicia a contagem.

## Compilar

Com Java 21, executa `./gradlew build` nesta pasta. O JAR fica em `build/libs`.
