"""Generate Banks & Heists' original Minecraft models and pixel textures."""
import json
import math
import random
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1] / "src/main/resources"
ASSETS = ROOT / "assets/banksheists"
TEX = ASSETS / "textures"

MATERIALS = {
    "steel": "#40585b", "iron": "#424849", "dark": "#202527", "bordeaux": "#483237",
    "brass": "#b18d51", "gold": "#e0bf79", "green": "#294c47", "marble": "#486d5e",
    "oak": "#644837", "walnut": "#47352d", "paper": "#d9c497", "lamp": "#e3b777",
    "mint": "#84d2a6", "red": "#a26154", "deep": "#171c1e"
}

def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n")

def texture(name, default):
    img = Image.new("RGB", (16, 16), default)
    draw = ImageDraw.Draw(img)
    rnd = random.Random(name)
    rgb = img.getpixel((0, 0))
    for _ in range(66):
        x, y = rnd.randrange(16), rnd.randrange(16)
        n = rnd.choice([-12, -6, -3, 5, 9])
        draw.point((x, y), tuple(max(0, min(255, v + n)) for v in rgb))
    if name in {"oak", "walnut", "bordeaux"}:
        for y in (4, 9, 14):
            draw.line((0, y, 15, y), tuple(max(0, v - 13) for v in rgb))
    if name == "marble":
        draw.line([(0, 9), (4, 8), (9, 9), (13, 6), (15, 5)], "#638777")
        draw.line([(5, 0), (6, 2), (10, 3), (12, 4)], "#557b6b")
    if name == "armor":
        draw.rectangle((0, 0, 15, 15), outline="#263638")
        draw.rectangle((1, 1, 14, 14), outline="#6b8684")
        for x, y in ((2, 2), (2, 13), (13, 2), (13, 13)):
            draw.point((x, y), "#ac9d80")
    path = TEX / "block" / (name + ".png")
    path.parent.mkdir(parents=True, exist_ok=True)
    img.save(path)

def cub(x, y, z, w, h, d, material, front=None, top=None):
    textures = dict.fromkeys(("north", "south", "west", "east", "up", "down"), material)
    if front:
        textures["south"] = front
    if top:
        textures["up"] = top
    return {"from": [x, y, z],
            "to": [round(x + w, 3), round(y + h, 3), round(z + d, 3)],
            "faces": {face: {"texture": "#" + value, "uv": [0, 0, 16, 16]}
                      for face, value in textures.items()}}

def ornament_panel(name, background, badge):
    img = Image.open(TEX / "block" / (background + ".png"))
    d = ImageDraw.Draw(img)
    d.rectangle((1, 1, 14, 14), outline="#987a4d")
    d.rectangle((2, 2, 13, 13), outline="#6d573c")
    for x, y in ((2, 2), (2, 13), (13, 2), (13, 13)):
        d.rectangle((x, y, x + 1, y + 1), fill="#c6a069")
    if badge == "lock":
        d.polygon([(8, 4), (11, 6), (11, 10), (8, 12), (5, 10), (5, 6)], outline="#d4b578")
        d.rectangle((7, 7, 8, 8), fill="#e0bf79")
        d.rectangle((8, 8, 8, 10), fill="#e0bf79")
    elif badge == "bars":
        d.polygon([(5, 4), (10, 4), (10, 10), (8, 12), (5, 10)], outline="#dec799")
        for x in (6, 8, 9):
            d.line((x, 6, x, 9), fill="#cdac74")
    img.save(TEX / "block" / (name + ".png"))

def flat_sprite(path, rows, colors):
    img = Image.new("RGBA", (16, 16))
    for y, row in enumerate(rows):
        for x, char in enumerate(row):
            if char in colors:
                img.putpixel((x, y), colors[char])
    path.parent.mkdir(parents=True, exist_ok=True)
    img.save(path)

def model(name, parts):
    materials = {entry["texture"][1:] for part in parts for entry in part["faces"].values()}
    model = {"ambientocclusion": False,
             "textures": {**{k: "banksheists:block/" + k for k in sorted(materials)}, "particle": "banksheists:block/dark"},
             "elements": parts,
             "display": {
                 "gui": {"rotation": [28, 155, 0], "scale": [.63, .63, .63]},
                 "ground": {"translation": [0, 3, 0], "scale": [.25, .25, .25]},
                 "fixed": {"scale": [.5, .5, .5]},
                 "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [.38, .38, .38]},
                 "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [.38, .38, .38]}
             }}
    write(ASSETS / "models/block" / (name + ".json"),model)

def states(name, directional=True, changes=False, icon=None):
    model_path = "banksheists:block/" + name
    variants = {"": {"model": model_path}}
    if directional:
        variants = {}
        for direction, rotation in (("south",0),("west",90),("north",180),("east",270)):
            for is_open in (False, True):
                location = model_path + ("_open" if changes and is_open else "")
                variants[f"facing={direction},open={str(is_open).lower()}"] = {"model":location,"y":rotation}
    write(ASSETS / "blockstates" / (name + ".json"), {"variants": variants})
    write(ASSETS / "models/item" / (name + ".json"), {"parent": icon or model_path})

def desk_top(texture_name, grid):
    img = Image.open(TEX / "block" / (texture_name + ".png"))
    d = ImageDraw.Draw(img)
    for x, y, color in grid:
        d.point((x, y), color)
    return img

for key, color in MATERIALS.items():
    texture(key, color)
texture("armor", "#486064")
ornament_panel("vault_panel", "dark", "")
ornament_panel("vault_side", "dark", "")
ornament_panel("bank_badge", "green", "lock")
ornament_panel("prison_badge", "iron", "bars")

glyphs = {"B":["110","101","110","101","110"],"A":["010","101","111","101","101"],
          "N":["101","111","111","111","101"],"K":["101","110","100","110","101"]}
for name, word in (("bank_sign","BANK"),):
    img = Image.new("RGB",(32,16),"#294c47")
    d=ImageDraw.Draw(img)
    d.rectangle((1,2,30,13),outline="#b89256")
    for i,c in enumerate(word):
        for y,row in enumerate(glyphs[c]):
            for x,pixel in enumerate(row):
                if pixel=="1":
                    d.point((8+i*4+x,6+y),"#f0d7a4")
    img.save(TEX/"block"/(name+".png"))

vault = [cub(.3,0,.4,15.4,1.35,15.1,"bordeaux"),cub(.3,14.7,.4,15.4,1.3,15.1,"bordeaux"),
         cub(.45,1.26,.5,15.1,.22,14.9,"brass"),cub(.45,14.48,.5,15.1,.23,14.9,"brass"),
         cub(.65,1.5,.65,14.7,13,1.1,"dark"),
         cub(.65,1.5,1.75,1.2,13,13.4,"dark"),cub(14.15,1.5,1.75,1.2,13,13.4,"vault_side"),
         cub(1.85,7.1,1.75,12.3,.55,10.8,"oak"),
         cub(2.7,1.7,5.9,10.6,2.4,7.3,"oak",front="vault_panel"),
         cub(6.9,2.7,13.21,2.2,.36,.38,"brass")]
for y in (2.5,11.3):
    vault.append(cub(.8,y,14.65,1.05,2.15,1.15,"brass"))
closed=vault+[cub(1.65,1.55,14.25,12.8,12.9,.8,"iron","vault_panel"),
              cub(5.7,6.65,15.05,2.7,2.65,.53,"brass"),
              cub(6.08,7.02,15.58,1.95,1.91,.16,"iron"),
              cub(8.9,7.25,15.05,.86,1.8,.9,"gold"),
              cub(8.9,8.8,15.6,1.4,.42,.33,"brass")]
opened=vault+[cub(1.27,1.55,14.4,.73,12.9,12.8,"vault_panel"),
              cub(1.1,6.6,19.65,.31,2.65,2.7,"brass"),
              cub(5.15,7.65,8.3,2.9,1,1.55,"gold"),cub(8.4,7.65,8.3,2.9,1,1.55,"gold")]
model("personal_vault",closed);model("personal_vault_open",opened);states("personal_vault",changes=True)

counter=[cub(.3,0,1.2,15.4,1.1,13.6,"walnut"),cub(.48,1.02,1.45,15.04,.24,13.3,"brass"),
         cub(.75,1.26,1.45,14.5,6.1,13.1,"walnut","bank_badge"),
         cub(0,7.36,.55,16,.55,15.05,"marble"),cub(.25,7.18,.73,15.5,.19,14.69,"brass"),
         cub(1.41,7.91,1.35,13.16,4.87,2.42,"walnut"),
         cub(1.34,12.78,1.23,13.32,.6,2.68,"oak"),
         cub(2.59,13.36,1.49,10.82,2.12,2.21,"green","bank_sign"),
         cub(3.88,15.49,1.54,8.24,.33,2.04,"brass"),
         cub(1.25,7.93,6.5,2.57,.28,2.55,"gold"),cub(2.31,8.2,7.6,.38,2.42,.4,"brass"),
         cub(.65,10.62,6.61,4,.65,1.67,"green",top="marble"),cub(.79,10.49,6.72,3.71,.13,1.39,"lamp"),
         cub(5.2,7.92,10.6,6.3,.14,3.34,"brass",top="dark"),
         cub(6.05,8.07,11.23,3.8,.1,1.61,"paper")]
for i in range(3):
    for j in range(2):
        x=2.7+i*3.57;y=8.36+j*2.03
        counter.extend([cub(x,y,3.76,3.2,1.69,.23,"green"),
                        cub(x+.43,y+.81,4,1.31,.45,.12,"paper"),
                        cub(x+2.35,y+.71,4,.38,.38,.24,"brass")])
for x in (1.2,13.8):
    counter.append(cub(x,1.28,14.52,.9,5.73,.46,"oak"))
model("bank_counter",counter);states("bank_counter")

prison=[cub(.43,0,.8,15.14,1.37,14.5,"iron"),
        cub(1.17,1.37,1.5,13.65,6.07,13.1,"oak","prison_badge"),
        cub(.22,7.44,.68,15.56,.86,14.82,"oak"),
        cub(.72,8.29,1.07,12.25,.62,1.21,"iron"),
        cub(.72,14.02,1.07,12.25,.84,1.21,"iron"),
        cub(2.43,8.3,6.14,7.58,.27,5.81,"red"),
        cub(2.72,8.57,6.4,3.33,.18,5.28,"paper"),
        cub(6.28,8.57,6.4,3.43,.18,5.28,"paper"),
        cub(11.34,8.3,8.3,1.92,.38,1.52,"iron"),
        cub(11.94,8.68,8.78,.53,.9,.51,"red"),
        cub(11.51,9.58,8.5,1.38,.33,1.07,"red"),
        cub(12.55,8.3,2.4,2.73,.5,2.65,"iron"),
        cub(12.83,8.8,2.65,2.1,1.91,2.10,"lamp"),
        cub(12.53,10.71,2.28,2.7,.47,2.81,"iron")]
for x in (1.05,3,5.16,7.31,9.47,11.95):
    prison.append(cub(x,8.9,1.48,.45,5.11,.48,"steel"))
for x,z in [(12.66,2.55),(14.79,2.55),(12.66,4.53),(14.79,4.53)]:
    prison.append(cub(x,8.79,z,.25,1.92,.25,"iron"))
model("prison_intake",prison);states("prison_intake")

def disc(cx,cy,z,r,depth,mat,res=1):
    out=[]
    for a in range(-r,r,res):
        mid = a + res/2
        span=max(0,math.floor(math.sqrt(max(0,r*r-mid*mid))*2)/2)
        if span:
            out.append(cub(cx-span,cy+a,z,span*2,res,depth,mat))
    return out

frame = [cub(0,0,1.3,16,16,13.5,"steel","armor")]
closed_door = frame + disc(8,8,15.05,16,0.27,"brass",2) + disc(8,8,15.35,15,0.29,"steel",2) + disc(8,8,15.65,13,0.34,"iron",2)
for i in range(16):
    x=8+14.2*math.cos(2*math.pi*i/16)
    y=8+14.2*math.sin(2*math.pi*i/16)
    closed_door.append(cub(round(x-.31,2),round(y-.31,2),15.69,.62,.62,.31,"gold" if i%4==0 else "steel"))
for i in range(16):
    a=2*math.pi*i/16;x,y=8+6.6*math.cos(a),8+6.6*math.sin(a)
    closed_door.append(cub(round(x-.84,2),round(y-.84,2),16,1.68,1.68,.64,"brass"))
for i in range(5):
    a=2*math.pi*i/5
    for j in range(2,7):
        x,y=8+j*math.cos(a),8+j*math.sin(a)
        closed_door.append(cub(round(x-.55,2),round(y-.55,2),16.01,1.1,1.1,.46,"brass"))
closed_door.append(cub(6.5,6.5,16.21,3,3,.6,"gold"))
open_door = [cub(0,0,1.3,16,16,.8,"deep"),
             cub(0,0,14.78,1,16,1.08,"brass"),cub(15,0,14.78,1,16,1.08,"brass"),
             cub(1,0,14.78,14,1,1.08,"brass"),cub(1,15,14.78,14,1,1.08,"brass"),
             cub(1.1,5.6,4.2,13.8,.7,9.7,"steel")]
for x,y in [(3.5,6.3),(7.7,6.3),(6.1,7.55)]:
    open_door.append(cub(x,y,8.9,3.7,1.25,3,"gold"))
for a in range(-16,16,2):
    run=math.floor(math.sqrt(16**2-(a+1)**2))
    open_door.append(cub(-1.7,8+a,12,1.42,2,max(1,run),"steel"))
model("treasury_door",closed_door);model("treasury_door_open",open_door)
model("treasury_door_item",frame+[cub(1.7,1.7,14.95,12.6,12.6,.7,"armor"),cub(5.2,5.2,15.67,5.6,5.6,.65,"brass")])
states("treasury_door",changes=True,icon="banksheists:block/treasury_door_item")
model("reinforced_wall",[cub(0,0,0,16,16,16,"armor")]);states("reinforced_wall",False)
model("treasury_core",[cub(0,0,0,16,16,16,"armor"),cub(4,4,15.91,8,8,.09,"deep"),
                       *[cub(4.5,i,15.93,7,.6,.07,"mint" if i==8 else "steel") for i in [5,6.5,8,9.5,11]]]);states("treasury_core",False)

sack=["................","................",".....HHHHHH.....","......HHHH......",
      "......TTTT......",".....TTTTTT.....","....HMMMMDDH....","...HMMMLMMDDH...",
      "...HMMMLMMDDH...","..HHMMLLMDDDDH..","..HMMMLMMDDDDH..","..HMMMMMDDDDDH..",
      "..HHMMMMDDDDHH..","...HHHHHHHHHH...","................","................"]
cuffs=["................","................","..AAAA....AAAA..",".ABBBBA..ABBBBA.",
       ".AB..BA..AB..BA.",".AB..BA..AB..BA.",".AB..BA..AB..BA.",".AB..BAAAAB..BA.",
       ".ABBBBAKKABBBBA.","..AAAA....AAAA.."]
flat_sprite(TEX/"item"/"loot_bag.png",sack,{"H":(57,43,52,255),"M":(121,84,82,255),"L":(172,119,112,255),"D":(85,58,69,255),"T":(205,166,105,255)})
flat_sprite(TEX/"item"/"handcuffs.png",cuffs,{"A":(39,56,60,255),"B":(161,179,176,255),"K":(232,196,134,255)})
for item in ("loot_bag","handcuffs"):
    write(ASSETS/"models/item"/(item+".json"), {"parent":"minecraft:item/generated","textures":{"layer0":"banksheists:item/"+item}})

loot_palette={"H":(57,43,52,255),"M":(121,84,82,255),"L":(172,119,112,255),"D":(85,58,69,255)}
for variant,colors in {
    "unlocked":{**loot_palette,"T":(106,219,177,255)},
    "seized":{"H":(57,43,52,255),"M":(80,84,90,255),"L":(119,127,134,255),"D":(62,65,74,255),"T":(169,132,119,255)}
}.items():
    name="loot_bag_"+variant
    flat_sprite(TEX/"item"/(name+".png"),sack,colors)
    write(ASSETS/"models/item"/(name+".json"), {"parent":"minecraft:item/generated","textures":{"layer0":"banksheists:item/"+name}})
path=ASSETS/"models/item/loot_bag.json"
bag_model=json.loads(path.read_text())
bag_model["overrides"]=[{"predicate":{"custom_model_data":index},"model":"banksheists:item/loot_bag_"+variant}
    for index,variant in enumerate(("unlocked","seized"),1)]
write(path,bag_model)

write(ASSETS/"lang/en_us.json",{
    "block.banksheists.personal_vault":"Personal Vault","block.banksheists.bank_counter":"Bank Counter",
    "block.banksheists.treasury_door":"Treasury Door","block.banksheists.prison_intake":"Prison Intake Desk",
    "block.banksheists.reinforced_wall":"Reinforced Wall","block.banksheists.treasury_core":"Treasury Core",
    "item.banksheists.loot_bag":"Loot Bag","item.banksheists.handcuffs":"Bounty Handcuffs"
})
recipes = {
    "personal_vault": (["III", "ICI", "IGI"], {"I":"iron_ingot","C":"chest","G":"gold_ingot"}),
    "bank_counter": ([" G ", "CEC", "PPP"], {"G":"gold_ingot","C":"chest","E":"emerald","P":"dark_oak_planks"}),
    "treasury_door": (["IBI", "BGB", "IBI"], {"I":"iron_block","B":"reinforced_wall","G":"gold_block"}),
    "prison_intake": (["III", "PBP", "PPP"], {"I":"iron_bars","P":"dark_oak_planks","B":"book"}),
    "reinforced_wall": (["ICI", "CSC", "ICI"], {"I":"iron_ingot","C":"cobbled_deepslate","S":"stone"}),
    "treasury_core": (["IRI", "RER", "IRI"], {"I":"iron_ingot","R":"redstone","E":"emerald_block"}),
    "handcuffs": (["C C", " I "], {"C":"chain","I":"iron_ingot"}),
}
for name,(pattern,keys) in recipes.items():
    write(ROOT/"data/banksheists/recipe"/(name+".json"),{
        "type":"minecraft:crafting_shaped","pattern":pattern,
        "key":{k:{"item":("banksheists:" if v=="reinforced_wall" else "minecraft:")+v} for k,v in keys.items()},
        "result":{"id":"banksheists:"+name,"count":4 if name=="reinforced_wall" else 1}
    })
