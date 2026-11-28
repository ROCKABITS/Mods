# Realm Barber 0.1.1

Mod de barbearia para Minecraft Java 1.21.1 e NeoForge 21.1.256. Um jogador trabalha no cabelo 3D de outro, madeixa a madeixa. O cliente acompanha o corte ao espelho e confirma o pagamento quando estiver satisfeito.

[Descarregar o JAR](../mod-pronto/realm-barber-0.1.1-neoforge-1.21.1.jar) · [Changelog](CHANGELOG.md) · [Ferramentas 3D para Blockbench](../media/realm-barber/tools/README.md)

![Corte numa cabeça de treino, com o pente e a tesoura nas mãos do jogador](../media/realm-barber/0.1.0/corte.jpg)

## Experimentar sozinho

1. Instala o JAR em `mods`. Em multijogador, instala a mesma versão no servidor e nos clientes.
2. No criativo, abre o separador **Realm Barber**. Com permissões de operador, `/barber kit` também entrega o equipamento. Em sobrevivência, a cadeira, a cabeça e as ferramentas têm receitas na bancada.
3. Coloca a **cabeça de treino**, leva o pente e a tesoura no inventário e clica nela com o botão direito.
4. Com a tesoura selecionada, segura o botão direito sobre uma madeixa e arrasta para cima. Larga o botão para manter o pente nessa altura. Clica junto à ponta para aparar pouco, ou mais perto da raiz para tirar comprimento.
5. Escolhe **Terminar corte** para guardar. A cabeça mostra o resultado no mundo e conserva o penteado quando a recolhes e voltas a colocar.

## Ferramentas e controlos

Os braços usam a tua skin e respeitam a mão principal escolhida nas opções do Minecraft. A ponta da ferramenta acompanha o rato e corta a madeixa que estás a tocar. Podes usar as ferramentas que trazes no inventário ou na mão secundária. No criativo tens acesso ao conjunto completo.

| Controlo | Ação |
| --- | --- |
| Botão esquerdo e arrastar | Aplicar a ferramenta por onde passas |
| Botão direito e arrastar para cima | Levantar uma madeixa com o pente |
| Botão do meio e arrastar, ou setas | Rodar a vista e ver o topo, os lados ou a nuca |
| 1 a 6 ou ícones na barra | Escolher máquina, tesoura, máquina de contornos, navalhete, pincel ou tónico |
| V ou voltar a selecionar a ferramenta | Alternar entre corte e transição, risca e molde, ou tinta na madeixa e nas pontas |
| Roda do rato | Escolher a altura da máquina ou a cor do pincel |
| G | Mostrar as guias da máquina e o comprimento da madeixa |
| T com um pente no inventário | Alternar entre cabelo liso, encaracolado e ondulado |
| Ctrl+Z ou **Desfazer** | Desfazer a última passagem |
| H | Mostrar os controlos durante o corte |

Os pentes de encaixe nº 1, nº 2 e nº 3 limitam a altura da máquina. Passar de novo com o mesmo pente mantém o comprimento. No modo de transição, trabalha a linha entre duas alturas. O navalhete rapa até à skin. O tónico volta a alongar os tufos na zona onde o aplicas.

O pincel usa as cores dos corantes disponíveis no inventário. O modo de molde da máquina de contornos usa o padrão de estandarte de Creeper. Nesta versão, os corantes, o padrão e o tónico são reutilizáveis.

## Atender outro jogador

O cliente senta-se na cadeira com o botão direito. O barbeiro clica no cliente ou na cadeira ocupada para propor um preço.

- **Carteira (€)** é a opção inicial quando o Realm Origins está instalado. Escreve o valor em euros, por exemplo **12,50**. Para cobrar pela carteira, os dois jogadores precisam de ter personagem criada.
- **Esmeraldas** permite cobrar entre 0 e 64 esmeraldas. Para mudar de moeda, clica no botão ao lado do preço. Quando jogas só com o Realm Barber, introduz diretamente o número de esmeraldas.

O cliente vê a moeda e o preço no convite, escreve o pedido e aceita a visita.

O cliente vê o progresso ao vivo e pode rodar a sua vista. Ao terminar, pode segurar **Espaço** para comparar com o original. Se aprovar, o servidor transfere o valor combinado para o barbeiro e guarda o novo penteado. Se faltar saldo, o cliente pode tentar novamente ou cancelar. As moedas e notas físicas do Realm Origins podem ser depositadas na carteira antes do corte. Recusar, sair da cadeira ou desligar antes da aprovação cancela a visita. As alterações aceites ficam visíveis aos restantes jogadores. O **espelho de mão** permite voltar a ver o resultado. Um capacete cobre o cabelo enquanto estiver equipado.

O cabelo do mod é uma camada 3D sobre a skin. Ao rapar uma zona, ficam visíveis os pixels originais da skin nessa zona.

## Compilar

Com Java 21, executa `./gradlew build` nesta pasta. O JAR fica em `build/libs`.
