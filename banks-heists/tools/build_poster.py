"""Rebuild the original letterpress artwork and the inventory sprite."""
from pathlib import Path
from math import cos, sin, pi
import random

import numpy as np
from PIL import Image, ImageDraw, ImageFont

out = Path(__file__).resolve().parents[1] / "src/main/resources/assets/banksheists/textures"
rng = np.random.default_rng(815)
random.seed(815)
W, H = 288, 384
Y, X = np.mgrid[:H, :W]
def grain(scale):
    small = Image.fromarray(rng.integers(0, 256, (max(2,H//scale),max(2,W//scale)),dtype=np.uint8))
    return np.asarray(small.resize((W,H),Image.Resampling.BICUBIC)).astype(float)/255-.5

edge=np.minimum.reduce((X,Y,W-1-X,H-1-Y))
age=grain(46)*22+grain(13)*12+grain(4)*9+rng.normal(0,4,(H,W))-24*np.exp(-edge/8)
for _ in range(32):
    x=random.randrange(W); y=random.choice([random.randrange(0,18),random.randrange(H-18,H)]) if random.random()<.5 else random.randrange(H)
    r=random.randrange(3,19);age-=random.uniform(2,10)*np.exp(-((X-x)**2+(Y-y)**2)/(2*r*r))
paper=np.clip(np.array([226,199,147])+age[:,:,None]*np.array([.82,1.,1.16]),0,255).astype('uint8')
ink=Image.new('L',(W,H));d=ImageDraw.Draw(ink)
def xy(x,y):return round(x*1.5),round(y*1.5)
def line(a,b,fill=235,width=1):d.line([xy(*a),xy(*b)],fill=fill,width=width)
def rect(x1,y1,x2,y2,fill=235,width=1):d.rectangle([xy(x1,y1),xy(x2,y2)],outline=fill,width=width)
def star(x,y,r):
    pts=[]
    for i in range(10):
        a=pi*i/5-pi/2;rad=r if i%2==0 else r*.43
        pts.append(xy(x+cos(a)*rad,y+sin(a)*rad))
    d.polygon(pts,fill=245)
# Six original wood-type capitals. Wide slab feet and split spurs survive Minecraft mip distances.
glyphs={
'W':(37,[[(0,0),(12,0),(10,3),(13,20),(17,7),(15,0),(25,0),(23,3),(26,20),(29,4),(27,0),(37,0),(34,5),(29,33),(21,33),(18,20),(14,33),(7,33),(2,5)]]),
'A':(29,[[(1,29),(5,26),(11,4),(9,0),(22,0),(20,4),(26,27),(29,29),(29,33),(15,33),(15,29),(18,27),(17,23),(10,23),(9,27),(12,29),(12,33),(0,33),(0,29)],[(12,18),(16,18),(14,9)]]),
'N':(30,[[(0,0),(10,0),(21,17),(21,6),(18,3),(18,0),(30,0),(30,3),(27,6),(27,33),(20,33),(9,15),(9,27),(12,30),(12,33),(0,33),(0,30),(3,27),(3,6),(0,3)]]),
'T':(28,[[(0,0),(28,0),(28,12),(25,12),(21,5),(18,5),(18,27),(22,30),(22,33),(6,33),(6,30),(10,27),(10,5),(7,5),(3,12),(0,12)]]),
'E':(26,[[(0,0),(26,0),(26,10),(23,10),(19,5),(12,5),(12,14),(17,14),(20,10),(20,22),(17,19),(12,19),(12,28),(20,28),(24,22),(26,22),(26,33),(0,33),(0,30),(4,27),(4,6),(0,3)]]),
'D':(29,[[(0,0),(17,0),(24,3),(28,9),(28,24),(24,30),(17,33),(0,33),(0,30),(4,27),(4,6),(0,3)],[(12,5),(12,28),(16,28),(19,25),(19,8),(16,5)]])}
span=sum(glyphs[ch][0] for ch in 'WANTED')+5*2
x=7
for ch in 'WANTED':
    width,shapes=glyphs[ch]
    for i,shape in enumerate(shapes):
        d.polygon([xy(x+a*178/span,10+b*1.15) for a,b in shape],fill=252 if i==0 else 0)
    x+=(width+2)*178/span

font='/usr/share/fonts/truetype/dejavu/DejaVuSerif-Bold.ttf'
def lettering(content,x,y,w,h):
    f=ImageFont.truetype(font,55)
    box=f.getbbox(content,stroke_width=0);m=Image.new('L',(box[2]-box[0],box[3]-box[1]))
    ImageDraw.Draw(m).text((-box[0],-box[1]),content,font=f,fill=255)
    ink.paste(m.resize(xy(w,h),Image.Resampling.LANCZOS),xy(x,y))

lettering('BRING IN ALIVE',38,53,116,8);star(29,57,3);star(163,57,3)
line((11,66),(181,66),220);rect(21,72,171,180,245,2);rect(23,74,169,178,160)
# Engraved sunburst behind the live skin portrait, clipped to the print frame.
rays=Image.new('L',(W,H));rd=ImageDraw.Draw(rays)
for i in range(112):
    a=2*pi*i/112;rd.line([xy(96,147),xy(96+170*cos(a),147+170*sin(a))],fill=60,width=1)
bounds=(*xy(25,76),*xy(168,177))
import PIL.ImageChops as ops
ink.paste(ops.lighter(ink.crop(bounds),rays.crop(bounds)),bounds[:2])
line((24,213),(168,213),180);lettering('REWARD UP TO',51,217,90,7)
line((57,248),(135,248),195);star(50,248,1.8);star(142,248,1.8)
# Ink breaks follow individual paper fibres.
a=np.asarray(ink).astype(float)/255
a*=np.clip(.95+grain(3)*.10+rng.normal(0,.04,(H,W)),0,1)
a[rng.random((H,W))<.010]*=.42
rgb=(paper*(1-a[:,:,None])+np.array([42,29,20])*a[:,:,None]).astype('uint8')
art=Image.fromarray(rgb)
(out/'entity').mkdir(exist_ok=True,parents=True)
art.quantize(colors=112).save(out/'entity/wanted_poster.png',optimize=True)
thumb=Image.new('RGBA',(48,48));tile=art.resize((31,44),Image.Resampling.LANCZOS)
thumb.paste(tile,(8,2));p=ImageDraw.Draw(thumb)
p.rectangle((18,17,28,26),fill='#795332');p.rectangle((20,19,26,25),fill='#b9925c')
p.rectangle((17,27,29,31),fill='#684a34');p.line((15,38,31,38),fill='#6b4c29',width=2)
thumb.save(out/'item/wanted_poster.png')
art.crop((0,0,16,16)).save(out/'block/poster_paper.png')
rating=Image.new('RGBA',(32,32))
points=[]
for i in range(10):
    angle=pi*i/5-pi/2
    radius=15 if i%2==0 else 6.7
    points.append((16+cos(angle)*radius,16+sin(angle)*radius))
ImageDraw.Draw(rating).polygon(points,fill=(48,34,23,255))
rating.save(out/'entity/wanted_star.png')
stamp=Image.new('RGBA',(232,82));sd=ImageDraw.Draw(stamp); red=(126,33,23,255)
sd.rounded_rectangle((2,2,229,79),radius=3,fill=(229,205,158,246),outline=red,width=4)
sd.rectangle((8,8,223,73),outline=red,width=1)
f=ImageFont.truetype(font,31);label='CAPTURED'
sd.text((116,29),label,anchor='mm',font=f,fill=red,stroke_width=0)
stamp.save(out/'entity/captured.png')
