# 배경이 있는 장면 캡처 2장(1컷, 2컷) -> 불투명 2컷 세로 시트 PNG. 2컷은 1컷에서 바뀐 곳만 갈아 끼운다.
import sys, numpy as np
from PIL import Image, ImageFilter
def run(p1,p2,out,box=(458,216,1166,550)):
    a=np.asarray(Image.open(p1).convert('RGB')).astype(int); b=np.asarray(Image.open(p2).convert('RGB')).astype(int)
    x0,y0,x1,y1=box; A=a[y0:y1,x0:x1]; best=None
    for dy in range(-6,7):
        for dx in range(-6,7):
            B=b[y0+dy:y1+dy,x0+dx:x1+dx]
            if B.shape!=A.shape: continue
            d=np.abs(A-B).mean()
            if best is None or d<best[0]: best=(d,dx,dy)
    d,dx,dy=best; B=b[y0+dy:y1+dy,x0+dx:x1+dx]
    m=(np.abs(A-B).sum(axis=2)>75)
    mi=Image.fromarray((m*255).astype('uint8')).filter(ImageFilter.MedianFilter(3)).filter(ImageFilter.MaxFilter(5))
    m=np.asarray(mi)>0
    C=A.copy(); C[m]=B[m]
    Image.fromarray(np.vstack([A,C]).astype('uint8')).save(out)
    return A.shape[1],A.shape[0],'바뀐 넓이 %.1f%%'%(100*m.mean()),'맞춤 오차 %.1f'%d,(dx,dy)
if __name__=="__main__":
    bx=tuple(int(v) for v in sys.argv[4].split(",")) if len(sys.argv)>4 else (458,216,1166,550)
    print(run(sys.argv[1],sys.argv[2],sys.argv[3],bx))
