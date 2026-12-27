# 캡처(폭 708, 대화 화면 일부) 2장에서 그림 위치를 찾아 2컷 세로 시트(708x334 x2)로 만든다
import sys, json, numpy as np
from PIL import Image, ImageFilter
D='/tmp/claude-tool-results/aac79772-0615-5ed0-b2d7-9d855c720913/mcp-claude-in-chrome-blob-'
def rect(a):
    # 그림은 폭 전체를 채운다: 대화 화면 바탕색과 다른 점이 줄의 85% 이상인 줄을 그림으로 본다
    bg=np.array([248,249,250]) if np.median(a[-3:,:20])>128 else np.median(a[-3:,:20].reshape(-1,3),axis=0)  # 대화 화면 바탕색 (밝은 화면·어두운 화면)
    rows=((np.abs(a[:,20:688]-bg).sum(axis=2)>14).mean(axis=1)>0.85)
    best=(0,0,0);y=0;H=len(rows)
    while y<H:
        if rows[y]:
            y2=y
            while y2<H and rows[y2:y2+3].any(): y2+=1
            if y2-y>best[0]: best=(y2-y,y,y2)
            y=y2
        else: y+=1
    return best
def run(p1,p2,out):
    a=np.asarray(Image.open(D+p1).convert('RGB')).astype(int)
    if p2 is None:
        h1,t1,_=rect(a)
        if not 385<=h1<=410: return 'FAIL 그림 높이 %d'%h1
        A=a[t1+50:t1+372]; Image.fromarray(np.vstack([A,A]).astype('uint8')).save(out); return '1컷만 (동작 없음)'
    b=np.asarray(Image.open(D+p2).convert('RGB')).astype(int)
    h1,t1,_=rect(a); h2,t2,_=rect(b)
    if not (385<=h1<=410 and 385<=h2<=410): return 'FAIL 그림 높이 %d %d'%(h1,h2)
    A=a[t1+50:t1+372]; best=None
    for dy in range(-4,5):
        B=b[t2+50+dy:t2+372+dy]
        if B.shape!=A.shape: continue
        d=np.abs(A-B).mean()
        if best is None or d<best[0]: best=(d,dy)
    d,dy=best; B=b[t2+50+dy:t2+372+dy]
    m=(np.abs(A-B).sum(axis=2)>75)
    m=np.asarray(Image.fromarray((m*255).astype('uint8')).filter(ImageFilter.MedianFilter(3)).filter(ImageFilter.MaxFilter(5)))>0
    C=A.copy(); C[m]=B[m]
    Image.fromarray(np.vstack([A,C]).astype('uint8')).save(out)
    return '바뀐 넓이 %.1f%% 오차 %.1f'%(100*m.mean(),d)
if __name__=='__main__':
    man=json.load(open('manifest.json'))
    only=sys.argv[1:]
    for k,(p1,p2) in man.items():
        if only and k not in only: continue
        print(k,run(p1,p2,k+'.png'))
