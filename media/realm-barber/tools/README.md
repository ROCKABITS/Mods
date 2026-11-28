# Realm Barber · ferramentas 3D

![Máquinas, ferramentas manuais e pentes de encaixe](ferramentas.jpg)

[Modelos editáveis para Blockbench](realm-barber-blockbench.zip) · [Pacote de recursos para Minecraft Java 1.21.1](realm-barber-tools-mc1.21.1.zip)

## Experimentar os modelos

Coloca o ZIP do pacote de recursos na pasta `resourcepacks` e ativa-o no Minecraft Java 1.21.1. Num mundo com comandos ativos, usa um destes comandos para ver a máquina, a tesoura e o pente em primeira pessoa.

```mcfunction
/give @s minecraft:stick[minecraft:custom_model_data=74101]
/give @s minecraft:stick[minecraft:custom_model_data=74104]
/give @s minecraft:stick[minecraft:custom_model_data=74103]
```

Com o pente selecionado, prime **F** para o passar para a mão secundária e seleciona a tesoura na hotbar.

| Modelo | Custom model data |
| --- | --- |
| Máquina de corte | 74101 |
| Máquina de contornos em T | 74102 |
| Pente de dentes finos e largos | 74103 |
| Tesoura aberta / fechada | 74104 / 74105 |
| Pentes de encaixe #1 / #2 / #3 | 74106 / 74107 / 74108 |
| Máquina de corte com pente #1 / #2 / #3 | 74109 / 74110 / 74111 |
| Navalhete | 74112 |
| Pincel de tinta | 74113 |
| Tónico de crescimento | 74114 |

O pacote apresenta as ferramentas como itens estáticos. As poses da tesoura e as três montagens da máquina permitem comparar o ponto de corte e a altura dos pentes.

![Pente na mão secundária com a tesoura e com a máquina, no Minecraft Java 1.21.1](primeira-pessoa.jpg)

## Editar no Blockbench

Abre um dos ficheiros `.bbmodel` da pasta [blockbench](blockbench). A textura está incluída em cada projeto. Na tesoura, cada lâmina e a respetiva pega formam um grupo com o pivô no parafuso central. Nas máquinas, o grupo da lâmina móvel pode ser selecionado separadamente.

Os modelos exportados e a textura comum estão em [assets/realmbarber](../../../realm-barber/src/main/resources/assets/realmbarber).
