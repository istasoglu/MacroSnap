import os,random,subprocess,sys,tempfile
from PIL import Image,ImageDraw,ImageFont,ImageFilter
src=open('e2e.py',encoding='utf8').read(); src=src[src.index('TR = ['):src.index("for i, a in enumerate((0, -6")]; src=src.replace('CASES','_C'); exec(src)
for name,rows,cols in (('bg',BG,(80,850,1350)),('en',EN,(80,700,1250)),('hu',HU,(80,850,1350))):
    random.seed(3); d=tempfile.mkdtemp(); f=ImageFont.truetype('arial.ttf',52)
    base=Image.new('RGB',(2100,1250),(95,90,80)); dr=ImageDraw.Draw(base); dr.rectangle((60,120,1940,1130),fill=(225,222,210))
    for y,r in enumerate(rows):
        for x,c in zip(cols,r): dr.text((x+40,190+y*112),c,font=f,fill=(40,40,40))
    for i in range(120):
        im=base.rotate(random.uniform(-5,5),resample=Image.BICUBIC,fillcolor=(95,90,80))
        im=im.resize((1050,625),Image.LANCZOS); bg=Image.new('RGB',(2100,1250),(95,90,80)); bg.paste(im,(525,312)); im=bg
        x=90+random.randint(-25,25); y=85+random.randint(-25,25)
        im=im.crop((x,y,x+1920,y+1080))
        im=im.filter(ImageFilter.GaussianBlur(random.uniform(4,8) if i%10<7 else random.uniform(0,.8)))
        im.save(f'{d}/{i:03}.jpg',quality=85)
    subprocess.run(['ffmpeg','-y','-loglevel','error','-framerate','10','-i',d+'/%03d.jpg','-c:v','libx264','-pix_fmt','yuv420p','-r','30',os.path.join(tempfile.gettempdir(),f'shaky_{name}.mp4')],check=True)
