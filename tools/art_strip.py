# 제미나이 그림 캡처 2장(1컷, 2컷) -> 배경이 투명한 2컷 세로 시트 PNG
import sys, numpy as np
from PIL import Image
def load(p): return np.asarray(Image.open(p).convert('RGB')).astype(int)
def outline(a):
    r,g,b=a[...,0],a[...,1],a[...,2]
    return (r<125)&(g<85)&(b<85)&(r-b>8)
def band(a):
    o=outline(a); rows=o.sum(axis=1)
    best=None; y=0; H=len(rows)
    while y<H:
        if rows[y]>0:
            y2=y
            while y2<H and (rows[y2:y2+4]>0).any(): y2+=1
            tot=rows[y:y2].sum()
            if best is None or tot>best[0]: best=(tot,y,y2)
            y=y2
        else: y+=1
    _,y0,y1=best
    cols=np.where(o[y0:y1].sum(axis=0)>0)[0]
    return int(cols.min()),y0,int(cols.max())+1,y1
def run(p1,p2,out,pad=10):
    a,b=load(p1),load(p2)
    x0,y0,x1,y1=band(a); u0,v0,u1,v1=band(b)
    P=24
    X0,Y0,X1,Y1=x0-P,y0-P,x1+P,y1+P
    A=a[Y0:Y1,X0:X1]
    ga=A.mean(axis=2)
    best=None
    for dy in range(-16,17):
        for dx in range(-16,17):
            sx,sy=X0+(u0-x0)+dx,Y0+(v1-y1)+dy
            if sx<0 or sy<0 or sy+A.shape[0]>b.shape[0] or sx+A.shape[1]>b.shape[1]: continue
            d=np.abs(b[sy:sy+A.shape[0],sx:sx+A.shape[1]].mean(axis=2)-ga).mean()
            if best is None or d<best[0]: best=(d,sx,sy)
    _,sx,sy=best
    B=b[sy:sy+A.shape[0],sx:sx+A.shape[1]]
    bg=np.median(A[:6].reshape(-1,3),axis=0)
    fa=np.abs(A-bg).sum(axis=2)>45; fb=np.abs(B-bg).sum(axis=2)>45
    diff=np.abs(A-B).sum(axis=2)>70
    # 조각(스프라이트)별로 너무 많이 바뀌었으면 1컷 그대로 둔다
    cols=(fa|fb).sum(axis=0)>0
    segs=[];x=0;W=len(cols)
    while x<W:
        if cols[x]:
            x2=x
            while x2<W and cols[x2:x2+8].any(): x2+=1
            segs.append((x,x2));x=x2
        else:x+=1
    C=A.copy(); fc=fa.copy(); info=[]
    for s,e in segs:
        n=max(1,(fa[:,s:e]|fb[:,s:e]).sum()); ch=(diff[:,s:e]&(fa[:,s:e]|fb[:,s:e])).sum()/n
        keep=ch<=0.42 and ch>0.004
        info.append((e-s,round(float(ch),3),'동작' if keep else ('그대로' if ch<=0.004 else '너무 달라 1컷 유지')))
        if keep:
            m=diff[:,s:e]
            C[:,s:e][m]=B[:,s:e][m]; fc[:,s:e][m]=fb[:,s:e][m]
    ys=np.where((fa|fc).sum(axis=1)>0)[0]; xs=np.where((fa|fc).sum(axis=0)>0)[0]
    t,bm,l,r=ys.min()-pad,ys.max()+1+pad,xs.min()-pad,xs.max()+1+pad
    def rgba(px,m):
        o=np.zeros(px.shape[:2]+(4,),'uint8');o[...,:3]=px;o[...,3]=m*255;return o[t:bm,l:r]
    f1,f2=rgba(A,fa),rgba(C,fc)
    sheet=np.vstack([f1,f2])
    Image.fromarray(sheet,'RGBA').save(out)
    return f1.shape[1],f1.shape[0],info,best[0]
if __name__=='__main__':
    print(run(*sys.argv[1:4]))
