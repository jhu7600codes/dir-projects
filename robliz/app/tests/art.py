# original textures: sky, shirt, sleeve, pants
import numpy as np, sys
from PIL import Image, ImageDraw, ImageFilter
rng=np.random.default_rng(7); O=sys.argv[1]
def noise(n,p,sx=1,sy=1):
    f=np.fft.fftfreq(n); X,Y=np.meshgrid(f*sx,f*sy); r=np.hypot(X,Y); r[0,0]=1
    a=np.fft.ifft2(np.fft.fft2(rng.normal(size=(n,n)))/r**p).real; return (a-a.mean())/a.std()
# sky
W,H=2048,1024; N=noise(1024,1.75); D=noise(1024,1.3)
u,v=np.meshgrid((np.arange(W)+.5)/W*2*np.pi,(np.arange(H)+.5)/H*np.pi); y=np.cos(v); s=np.sin(v)
k=1/(np.maximum(y,0)+.16); px=np.cos(u)*s*k; pz=np.sin(u)*s*k
def smp(A,c): 
    X=(px*c)%1024; Y=(pz*c*1.7)%1024; x0=X.astype(int);y0=Y.astype(int);fx=X-x0;fy=Y-y0;g=lambda a,b:A[(y0+b)%1024,(x0+a)%1024]
    return (g(0,0)*(1-fx)+g(1,0)*fx)*(1-fy)+(g(0,1)*(1-fx)+g(1,1)*fx)*fy
c=smp(N,95)+.35*smp(D,240); cl=np.clip((c-.35)/1.5,0,1)**.9*np.clip(y*9,0,1)*.85
hor=np.array([200,226,236.]);top=np.array([44,122,205.]);mid=np.array([98,173,228.]);t=np.clip(y,0,1)[...,None]
a=np.where(t<.35,hor+(mid-hor)*(t/.35)**.75,mid+(top-mid)*((t-.35)/.65)**.8)
a=np.where(y[...,None]<0,hor+(np.array([150,196,218.])-hor)*np.clip(-y*3,0,1)[...,None],a)
a=a+(np.array([246,249,252.])-a)*cl[...,None]; Image.fromarray(a.clip(0,255).astype('uint8')).save(O+'/sky.jpg',quality=90)
def folds(w,h,amt=.1,sx=1,sy=2.2):
    n=np.asarray(Image.fromarray(noise(512,1.9,sx,sy).astype('float32')).resize((w,h))); g=np.gradient(n); e=(g[0]+g[1]); e/=e.std()
    return np.clip(.9+amt*.55*np.tanh(e)+.035*n,.5,1.06)
def denim(w,h): return 1+.035*rng.normal(size=(h,w))
def save(L,M,n):
    a=np.dstack([np.repeat((np.clip(L,0,1)*255)[...,None],3,2),np.clip(M,.02,1)*255]).astype('uint8'); Image.fromarray(a,'RGBA').save(f'{O}/{n}.png')
def lines(w,h,fn):
    i=Image.new('L',(w*2,h*2),0); fn(ImageDraw.Draw(i)); return np.asarray(i.resize((w,h),1))/255.
# shirt: goes around the body, the front is the middle third
w,h=768,256; L=folds(w,h)*denim(w,h); M=np.ones((h,w)); X,Y=np.meshgrid(np.arange(w),np.arange(h)); cx=384
half=36+10*np.sin(Y/70.)-10*(Y/h); tee=np.abs(X-cx)<half; und=folds(w,h,.05); L=np.where(tee,.97*und,L); M=np.where(tee,.02,M)
sh=np.exp(-np.maximum(half-np.abs(X-cx),0)/7)*tee; L*=1-.45*sh; edge=np.exp(-((np.abs(X-cx)-half-5)/3.)**2); L*=1-.22*edge
def f(d):
    for s in (-1,1):
        x=lambda q:(cx+s*q)*2
        d.line([x(44),0,x(66),60,x(38),96],fill=255,width=5); d.line([x(20),0,x(38),96],fill=200,width=4) # collar
        d.rectangle(sorted([x(62),x(106)])[:1]+[176]+sorted([x(62),x(106)])[1:]+[256],outline=170,width=3); d.line([x(62),196,x(84),208,x(106),196],fill=170,width=3)
        d.line([x(126),0,x(120),512],fill=110,width=3)
    d.line([0,478,1536,478],fill=170,width=3); d.line([0,40,(cx-128)*2,40],fill=120,width=3); d.line([(cx+128)*2,40,1536,40],fill=120,width=3)
l=lines(w,h,f)*(~tee|(Y<50)); L*=1-.42*l; L=L*(1-.2*np.clip((Y-215)/60,0,1)); save(L,M,'shirt')
# t-shirt
L=folds(w,h,.05); L*=1-.25*lines(w,h,lambda d:(d.arc([(cx-44)*2,-80,(cx+44)*2,60],0,180,fill=255,width=7),d.line([0,488,1536,488],fill=160,width=3))); save(L,np.ones((h,w)),'tee')
# sleeve
w,h=256,256; L=folds(w,h,.13)*denim(w,h); L*=1-.4*lines(w,h,lambda d:(d.line([0,446,512,446],fill=255,width=4),d.line([120,446,120,512],fill=200,width=3))); save(L,np.ones((h,w)),'sleeve')
# pants
L=folds(w,h,.12)*denim(w,h); Y=np.mgrid[0:h,0:w][0]; L*=1+.13*np.exp(-((Y-120)/42.)**2)-.1*np.clip((Y-190)/60,0,1)
L*=1-.4*lines(w,h,lambda d:(d.line([0,34,512,34],fill=255,width=4),d.line([128,34,128,512],fill=190,width=3),d.line([384,34,384,512],fill=190,width=3),d.arc([150,-40,260,90],20,120,fill=220,width=4),d.line([0,494,512,494],fill=200,width=3))); save(L,np.ones((h,w)),'pants')
