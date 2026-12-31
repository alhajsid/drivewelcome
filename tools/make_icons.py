# Regenerates launcher icons + Play icon (requires Pillow). Run from repo root.
from PIL import Image, ImageDraw, ImageFilter
import os
S=1024
img=Image.new('RGB',(S,S),(10,18,38))
d=ImageDraw.Draw(img,'RGBA')
# vertical gradient
for y in range(S):
    t=y/S
    d.line([(0,y),(S,y)],fill=(int(16-12*t),int(28-21*t),int(54-39*t)))
# glow
glow=Image.new('RGBA',(S,S),(0,0,0,0)); gd=ImageDraw.Draw(glow)
gd.ellipse([112,560,912,920],fill=(34,211,238,90))
img.paste(Image.alpha_composite(img.convert('RGBA'),glow.filter(ImageFilter.GaussianBlur(90))).convert('RGB'),(0,0))
d=ImageDraw.Draw(img,'RGBA')
# ring
d.ellipse([212,112,812,712],outline=(34,211,238,255),width=26)
d.ellipse([262,162,762,662],outline=(34,211,238,110),width=8)
# car silhouette (silver) inside ring lower
car=[(300,560),(330,500),(430,478),(500,410),(620,410),(700,478),(760,500),(772,560),(730,575),(690,575)]
d.polygon(car,fill=(226,232,240,255))
# glass
d.polygon([(455,478),(515,428),(610,428),(665,478)],fill=(16,30,46,255))
# wheels
for cx in (400,660):
    d.ellipse([cx-52,520,cx+52,624],fill=(8,10,14,255))
    d.ellipse([cx-30,542,cx+30,602],fill=(148,163,184,255))
    d.ellipse([cx-9,563,cx+9,581],fill=(34,211,238,255))
# headlight
d.polygon([(308,528),(360,520),(352,540),(312,544)],fill=(224,242,254,255))
# ground line
d.rounded_rectangle([272,648,752,664],radius=8,fill=(34,211,238,220))
os.makedirs('play-store',exist_ok=True)
img.save('play-store/icon-512.png')
sizes={'mdpi':48,'hdpi':72,'xhdpi':96,'xxhdpi':144,'xxxhdpi':192}
base='app/src/main/res'
for name,sz in sizes.items():
    os.makedirs(f'{base}/mipmap-{name}',exist_ok=True)
    img.resize((sz,sz),Image.LANCZOS).save(f'{base}/mipmap-{name}/ic_launcher.png')
    # round
    m=Image.new('L',(sz,sz),0); ImageDraw.Draw(m).ellipse([0,0,sz,sz],fill=255)
    r=img.resize((sz,sz),Image.LANCZOS).convert('RGBA'); r.putalpha(m)
    r.save(f'{base}/mipmap-{name}/ic_launcher_round.png')
# adaptive foreground 432
fg=Image.new('RGBA',(432,432),(0,0,0,0))
fg.paste(img.resize((340,340),Image.LANCZOS),(46,46))
os.makedirs(f'{base}/drawable',exist_ok=True)
fg.save(f'{base}/drawable/ic_launcher_foreground.png')
print('ok')
