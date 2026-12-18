"""Offline orthographic turntable generator. Pillow only. Front at negative X."""
from PIL import Image,ImageDraw
from math import sin,cos,pi
S=3
def render(mode,angle):
    spy=mode=='spyder'
    race=mode=='race'
    a=angle*pi/180
    co,si=cos(a),sin(a)
    im=Image.new('RGB',(480*S,220*S))
    d=ImageDraw.Draw(im)
    def p(x,y,z):
        return (round((240+94*(x*si+y*co))*S),round((162-94*z+18*(y*si-x*co))*S))
    def face(c,*v): d.polygon([p(*q) for q in v],fill='#'+c)
    def line(c,*v,w=1): d.line([p(*q) for q in v],fill='#'+c,width=max(1,round(S*w)),joint='curve')
    def band(c,l,r): 
        for i in range(len(l)-1): face(c,l[i],r[i],r[i+1],l[i+1])
    def ring(x,y,z,r):return [(x+r*cos(t*pi/24),y,z+r*sin(t*pi/24)) for t in range(49)]
    def tyre(x,k):
        y=k*.93
        band('111828',ring(x,y,.36,.37),ring(x,y-k*.23,.36,.37))
        for r,c in [(.367,'253651'),(.355,'080c17'),(.30,'161c28'),(.282,'93afcc'),(.271,'030a17'),(.21,'283041'),(.188,'0e1624')]:
            face(c,*ring(x,y,.36,r))
        for i in range(10):
            t=i*pi/5
            def spoke(r,b):return (x+r*cos(t+b),y,.36+r*sin(t+b))
            face('6484a6' if race else 'c6ddf0',spoke(.05,0),spoke(.27,.21),spoke(.27,.31),spoke(.05,.5))
            line('405065',spoke(.05,0),spoke(.27,.21))
        face('091125',*ring(x,y,.36,.068))
        face('00cdff',*ring(x,y,.36,.032))
    for i in range(18,0,-1):
        d.polygon([p((2+i*.022)*cos(j*pi/40),(1+i*.02)*sin(j*pi/40),0) for j in range(80)],fill=(0,20-i,48-2*i))
    for x in [-1.4,1.38]:tyre(x,-1)
    # Longitudinal body sections: nose, hood, shoulder, roof crown and glass width.
    profile=[(-2.28,.70,.71,.56),(-2.12,.82,.84,.66),(-1.68,.91,.92,.76),(-1.12,.95,.96,.78),(-.88,1,1.08,.76),(-.24,1.02,1.40,.66),(.12,1.03,1.45,.64),(.58,1.05,1.43,.66),(1.08,1.06,1.27,.69),(1.68,1.06,1.1,.75),(2.09,1,1.01,.73),(2.25,.93,.95,.66)]
    if spy: profile=[(-2.28,.49,.5,.6),(-2.1,.61,.63,.67),(-1.58,.82,.75,.76),(-1.14,.79,.78,.77),(-.94,.79,.89,.73),(-.39,.81,1.19,.60),(-.18,.81,1.22,.61),(.43,.82,1.18,.6),(.82,.86,1,.68),(1.36,.92,.94,.78),(2,.86,.87,.74),(2.23,.76,.78,.67)]
    def sec(i,k):
        x,h,t,b=profile[i];y=[.65,.82,.92,.91,.9,.89,.89,.89,.9,.92,.88,.73][i]*k
        return [(x,y*.91,.14),(x,y,.2),(x,y,.34),(x,y*.98,h*.81),(x,y,h-.035),(x,y*.97,h),(x,b*k,t-.032),(x,0,t)]
    def end(i):
        l,r=sec(i,-1),sec(i,1)
        for j,c in enumerate(['008cff','001952','063585','135bcc','78eaff','145dcd','2065db']):face(c,l[j],r[j],r[j+1],l[j+1])
        x=profile[i][0]
        def rect(c,y1,y2,h1,h2):face(c,(x,y1,h1),(x,y1,h2),(x,y2,h2),(x,y2,h1))
        if i==0:
            h=.43 if spy else .60
            face('030915',(x,-.62,h),(x,.62,h),(x,.36,.34),(x,-.36,.34))
            rect('020614',-.4,.4,.2,.32)
            for k in (-1,1):
                rect('030a18',.45*k,.62*k,.21,.32)
                rect('bcffff',.33*k,.64*k,h-.04,h+.015)
            rect('b9d8e8',-.055,.055,h-.085,h)
        else:
            h=.68 if spy else .84
            rect('030818',-.73,.73,h-.13,h+.04)
            for k in (-1,1):
                rect('ff204e',.24*k,.73*k,h-.045,h)
                rect('ff8a96',.28*k,.73*k,h-.02,h)
                rect('899db8',.42*k,.57*k,.23,.28)
            rect('090e19',-.24,.24,.39,.55)
    end(11 if co>=0 else 0)
    for k in [-1,1]:
        for i in (reversed(range(11)) if co>=0 else range(11)):
            l,r=sec(i,k),sec(i+1,k)
            colors=['057aff','001444','0032a7','0858ed','5cd8ff','236afa','0d53ce']
            if 3<=i<=8:colors[5]='102138' if i in (3,4,8) else '050e20'
            if i in (3,4,7,8):colors[6]='162c46' if i in (4,7) else '081729'
            if race and i<3:colors[6]='151d2c'
            if spy and i in (5,6):colors[6]='080b16'
            for j in range(7):face(colors[j],l[j],r[j],r[j+1],l[j+1])
            line('61bfff',l[6],r[6],w=.8)
            if k==1:
                line('a5faff',l[5],r[5])
                line('01113e',l[3],r[3],w=.7)
                if i in (3,6,8):line('041536',l[1],l[3],l[5],l[6],w=2 if i==6 else .7)
        if k<0:continue
        if spy:face('020b18',(.5,.92,.76),(1.12,.92,.82),(.77,.92,.28),(.41,.92,.18),(.64,.92,.46))
        if race:
            for x in [-.95,-.36,.23]:face('000a20',(x,.92,.26),(x+.98,.92,.84),(x+.38,.92,.3))
            line('00d7ff',(-1,.92,.19),(1,.92,.19),w=2)
        for x in ([.29] if spy else [0,.84]):line('051c4b',(x,.91,.73 if spy else .94),(x+.14,.91,.74 if spy else .95),w=3)
        line('08172f',(-.75,.9,.82 if spy else 1),(-.67,1.04,.92 if spy else 1.09),w=6)
        line('2586ff',(-.76,1.04,.93 if spy else 1.1),(-.57,1.04,.93 if spy else 1.1),w=5)
        for x in [-1.4,1.38]:
            arc=ring(x,.93,.36,.394)[:25]
            face('020610',*arc,(x-.39,.93,.14),(x+.39,.93,.14))
            line('379fff',*arc,w=1.4)
            tyre(x,1)
        if angle>=150:continue
        line('e4ffff',sec(0,1)[5],sec(1,1)[5],(-1.74,.9,.82 if spy else .9),w=4)
        if angle<=30:continue
        line('ff2244',sec(11,1)[4],sec(10,1)[4],(1.79,.91,.85 if spy else 1.02),w=5)
    end(0 if co>=0 else 11)
    if race or spy:
        h=1.28 if race else 1.04
        for k in [-.56,.56]:line('27364f',(1.91,k,h-.26),(2,k,h),w=5)
        face('253953',(1.88,-1,h),(2.15,-1,h),(2.15,1,h),(1.88,1,h))
        line('42bbff',(2.15,-1,h),(2.15,1,h))
    if angle in (0,180):
        if angle==0: im.paste(im.crop((0,0,240*S,220*S)).transpose(Image.Transpose.FLIP_LEFT_RIGHT),(240*S,0))
        else: im.paste(im.crop((240*S,0,480*S,220*S)).transpose(Image.Transpose.FLIP_LEFT_RIGHT),(0,0))
    return im.resize((480,220),Image.Resampling.LANCZOS)
if __name__=='__main__':
    for name in ['civic','race','spyder']:
        sheet=Image.new('RGB',(480*4,220*5))
        for i in range(19):sheet.paste(render(name,i*10),(480*(i%4),220*(i//4)))
        sheet.save(name+'.webp',quality=89)
