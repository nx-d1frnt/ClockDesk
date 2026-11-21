import subprocess,json,pathlib
out=pathlib.Path(__file__).resolve().parent
p=subprocess.Popen(['figcraft-cli','mcp'],stdin=subprocess.PIPE,stdout=subprocess.PIPE,text=True)
i=0
def rpc(m,a):
 global i
 i+=1;p.stdin.write(json.dumps(dict(jsonrpc='2.0',id=i,method=m,params=a))+'\n');p.stdin.flush();r=json.loads(p.stdout.readline());return r['result']
rpc('initialize',dict(protocolVersion='2025-06-18',capabilities={},clientInfo=dict(name='codex',version='1')))
def tool(n,a):
 r=rpc('tools/call',dict(name=n,arguments=a))
 if r.get('isError'):raise Exception(r)
 return json.loads(r['content'][0]['text'])
def cmd(c,a):return tool('run_command',dict(command=c,params=a))
def node(t,name,x,y,w,h,parent=None,**props):
 a=dict(type=t,name=name,x=x,y=y,width=w,height=h,props=props)
 if parent:a['parent']=parent
 return cmd('node.create',a)['id']
coral='#FF887F';ink='#FFDFD9';muted='#C8AAA5';surface='#302422'
def txt(f,s,x,y,w,size=20,color=ink,font='Inter',style='Regular',align='left'):
 return node('text',s,x,y,w,size*1.45,f,characters=s,fontFamily=font,fontStyle=style,fontSize=size,fill=color,textAutoResize='none',textAlign=align)
def box(f,name,x,y,w,h,c=surface,r=28):return node('rectangle',name,x,y,w,h,f,fill=c,cornerRadius=r)
frames=[]
def frame(name,x,y,w,h):
 f=node('frame',name,x,y,w,h,fill='#171311',clip=True);frames.append(f);return f
cmd('file.new',dict(name='ClockDesk · Material 3 Expressive'))
root=out.parents[2]
for fn in ['cherry_bomb_one.ttf','googlesansflex.ttf']:
 print(cmd('text.loadFont',dict(path=str(root/'app/src/main/res/font'/fn))))
def bg(f,w,h):
 node('rectangle','Tonal background',0,0,w,h,f,fills=[dict(type='linearGradient',stops=['#162C29','#2E1C19'],**{'from':[0,0],'to':[1,1]})])
 node('ellipse','Ambient green',w*.35,h*.25,w*.9,h*1.2,f,fills=[dict(type='radialGradient',stops=['#3B6B5638','#31574400'])])
def chip(f,s,x,y,w):
 box(f,s,x,y,w,48,'#3D2B28',24);txt(f,s,x+18,y+10,w-30,18,coral)
def music(f,x,y,w):
 box(f,'Now playing container',x,y,w,104,'#3B2825',32)
 box(f,'Artwork',x+16,y+16,72,72,'#557365',22)
 txt(f,'♫',x+32,y+27,48,32,'#D3EBCF')
 txt(f,'This Is It',x+106,y+18,w-120,21,ink,style='Medium')
 txt(f,'Data Slayer',x+106,y+48,w-120,16,muted)
 node('vector','Expressive wave',x+106,y+81,w-142,8,f,path='M 0 4 Q 8 -4 16 4 T 32 4 T 48 4 T 64 4 T 80 4 T 96 4',fill='none',stroke=coral,strokeWeight=3,strokeCap='round')
f=frame('01 · Landscape · 1200 × 750',0,0,1200,750);bg(f,1200,750)
txt(f,'06',54,68,450,242,coral,'Cherry Bomb One');txt(f,'59',54,315,450,242,coral,'Cherry Bomb One')
txt(f,'Пятница,',540,206,570,44,ink,'Google Sans Flex',style='Bold');txt(f,'30 октября',540,261,580,44,ink,'Google Sans Flex',style='Bold')
chip(f,'☁   11°  ·  Облачно',544,350,250);chip(f,'Будильник  07:30',810,350,270)
music(f,544,468,536)
f=frame('02 · Portrait · 450 × 900',1290,0,450,900);bg(f,450,900)
txt(f,'Пятница, 30 октября',28,68,394,23,ink,'Google Sans Flex',style='Medium',align='center')
txt(f,'06',34,119,382,224,coral,'Cherry Bomb One',align='center');txt(f,'59',34,342,382,224,coral,'Cherry Bomb One',align='center')
chip(f,'☁  11°',42,628,142);chip(f,'07:30',200,628,208)
music(f,24,728,402)
f=frame('03 · Night · Reduced luminance',0,850,1200,750)
box(f,'Black OLED background',0,0,1200,750,'#000000',0)
txt(f,'06:59',174,188,850,186,'#A57C70','Cherry Bomb One',align='center')
txt(f,'Пятница, 30 октября',320,444,560,26,'#8B6B62',align='center')
txt(f,'Будильник 07:30',350,510,500,20,'#775C55',align='center')
f=frame('04 · Burn-in protection · Settings',1830,0,480,1080)
txt(f,'‹',24,28,40,34,coral);txt(f,'Защита экрана',26,100,428,35,ink,'Google Sans Flex',style='Bold')
txt(f,'Для длительной работы заставки',26,155,428,17,muted)
box(f,'Master protection',20,209,440,106,'#62423A',30)
txt(f,'Защита от выгорания',40,232,310,21,ink,style='Medium');txt(f,'Включена',40,268,280,16,ink)
def toggle(f,x,y,on=True):
 box(f,'Switch track',x,y,52,32,coral if on else '#5B4540',16);node('ellipse','Switch thumb',x+25 if on else x+5,y+5,22,22,f,fill='#4C2721' if on else muted)
toggle(f,387,247)
rows=[('Мягкое смещение','Весь экран · каждые 60 секунд',True),('Смена композиции','Каждые 15 минут · плавный переход',True),('Ночное затемнение','Автоматически · с 23:00 до 07:00',True),('Чёрный фон ночью','Для OLED / AMOLED',True),('Скрывать лишние элементы','Музыку и погоду после 5 минут',True)]
for n,(title,sub,on) in enumerate(rows):
 y=333+n*104;box(f,title,20,y,440,98,surface,22);txt(f,title,38,y+16,340,19,ink,style='Medium');txt(f,sub,38,y+49,340,14,muted);toggle(f,389,y+30,on)
box(f,'Movement range',20,866,440,94,surface,22);txt(f,'Амплитуда смещения',38,882,320,19);txt(f,'Низкая     •     Средняя     •     Высокая',38,920,390,16,coral)
txt(f,'Снижает риск выгорания, но не исключает его.\nСмещение учитывает безопасные отступы.',26,986,428,14,muted)
tool('save_file',dict(path=str(out/'ClockDesk-Expressive.figcraft')))
for fid,name in zip(frames,['landscape','portrait','night','settings']):
 cmd('file.export',dict(ids=[fid],format='png',path=str(out/(name+'.png'))))
p.terminate()
