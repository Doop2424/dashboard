import json,shutil,os
from PIL import Image
NAMES={'cafe':'카페','fastfood':'패스트푸드','mart':'마트','work':'직장','meeting':'미팅·접수','taxi':'택시','food':'식당','talk':'잡담','street':'길 찾기','delivery':'배달 주문','bar':'술집·바','hotel':'숙소','transit':'버스·지하철','clothes':'옷가게','gym':'헬스장','sight':'관광지','trouble':'문제 상황','phone':'전화 예약','plane':'비행기 안','sim':'유심·통신','laundry':'세탁소','cinema':'영화관·공연','car':'렌터카·주유','bank':'환전·ATM','post':'우체국·택배','hair':'미용실','imm':'입국심사','pharm':'약국','clinic':'병원','home':'집·이웃','air':'공항·환승','sos':'긴급 상황'}
W='/home/claude/widget/content/'
m={}
for k,n in NAMES.items():
    if os.path.exists(k+'.png'):
        im=Image.open(k+'.png').convert('RGB'); im.quantize(128,dither=Image.Dither.NONE).save(W+'art/'+k+'.png')
        import hashlib
        m[n]=[k+'.png',im.width,im.height//2,hashlib.md5(open(W+'art/'+k+'.png','rb').read()).hexdigest()[:6]]
json.dump(m,open(W+'art.json','w',encoding='utf-8'),ensure_ascii=False,indent=1)
print(len(m),'장',[n for n in NAMES.values() if n not in m])
