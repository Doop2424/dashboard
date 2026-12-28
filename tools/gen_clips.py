"""content/*.json 을 검사하고, 녹음이 없는 영어 문장의 음성 파일을 만든다.

- 녹음 파일 이름: 문장의 MD5 앞 10자리 + .mp3 (앱이 같은 규칙으로 찾는다)
- 상대의 말(picks.json 과 talks.json 의 said)은 여러 목소리를 돌려 쓰고, 내가 하는 말(고르기의 정답, 카드 표현 a·n)은 한 목소리
"""
import hashlib, json, os, subprocess, sys, urllib.request

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "content")
CLIPS = os.path.join(ROOT, "clips")
MODEL_URL = "https://github.com/thewh1teagle/kokoro-onnx/releases/download/model-files-v1.0/"
VOICES = ["am_michael", "af_bella", "am_adam", "af_sarah", "am_eric", "af_nova"]


def fail(msg):
    print("내용 오류: " + msg)
    sys.exit(1)


def load(name):
    try:
        with open(os.path.join(ROOT, name), encoding="utf-8") as f:
            data = json.load(f)
    except Exception as e:
        fail(f"{name} 을 읽을 수 없습니다 ({e})")
    if not isinstance(data, list) or not data:
        fail(f"{name} 은 비어 있지 않은 목록이어야 합니다")
    return data


cards, picks = load("cards.json"), load("picks.json")
for i, c in enumerate(cards, 1):
    if not c.get("q") or not c.get("a"):
        fail(f"cards.json {i}번째: q(상황)와 a(표현)가 필요합니다")
for i, p in enumerate(picks, 1):
    o = p.get("o")
    if not p.get("q") or not p.get("said") or not isinstance(o, list) or len(o) != 3:
        fail(f"picks.json {i}번째: q, said, 보기 3개(o)가 필요합니다")
    if any(not isinstance(x, list) or len(x) < 3 or not x[0] for x in o) or sum(1 for x in o if x[1] == 1) != 1:
        fail(f"picks.json {i}번째: 보기는 [대답, 1 또는 0, 이유] 이고 정답(1)은 하나여야 합니다")

talks = []
if os.path.exists(os.path.join(ROOT, "talks.json")):
    talks = load("talks.json")
for i, t in enumerate(talks, 1):
    turns = t.get("turns")
    if not t.get("s") or not t.get("q") or not isinstance(turns, list) or not turns:
        fail(f"talks.json {i}번째: s(상황), q(설명), turns(주고받는 말)가 필요합니다")
    for j, p in enumerate(turns, 1):
        o = p.get("o")
        if not p.get("said") or not isinstance(o, list) or len(o) != 3:
            fail(f"talks.json {i}번째 대화의 {j}번째 말: said, 보기 3개(o)가 필요합니다")
        if any(not isinstance(x, list) or len(x) < 3 or not x[0] for x in o) or sum(1 for x in o if x[1] == 1) != 1:
            fail(f"talks.json {i}번째 대화의 {j}번째 말: 보기는 [대답, 1 또는 0, 이유] 이고 정답(1)은 하나여야 합니다")

todo, seen = [], set()
for i, p in enumerate(picks):
    todo.append((p["said"], VOICES[i % len(VOICES)]))
    # 통하는 대답(정답)도 내 목소리 역할의 음성으로 녹음한다
    todo.append((next(x[0] for x in p["o"] if x[1] == 1), "af_heart"))
    if p.get("n"):
        todo.append((p["n"], "af_heart"))
for c in cards:
    todo.append((c["a"], "af_heart"))
    if c.get("n"):
        todo.append((c["n"], "af_heart"))
# 이어지는 대화: 한 대화 안에서는 상대의 목소리가 같아야 한다
for i, t in enumerate(talks):
    for p in t["turns"]:
        todo.append((p["said"], VOICES[i % len(VOICES)]))
        todo.append((next(x[0] for x in p["o"] if x[1] == 1), "af_heart"))
        if p.get("n"):
            todo.append((p["n"], "af_heart"))
os.makedirs(CLIPS, exist_ok=True)
missing = []
for text, voice in todo:
    h = hashlib.md5(text.encode("utf-8")).hexdigest()[:10]
    if h in seen:
        continue
    seen.add(h)
    if not os.path.exists(os.path.join(CLIPS, h + ".mp3")):
        missing.append((text, voice, h))
print(f"문장 {len(seen)}개, 새로 녹음할 문장 {len(missing)}개")
if not missing:
    sys.exit(0)

import soundfile as sf
from kokoro_onnx import Kokoro

for name in ("kokoro-v1.0.int8.onnx", "voices-v1.0.bin"):
    if not os.path.exists(name):
        urllib.request.urlretrieve(MODEL_URL + name, name)
k = Kokoro("kokoro-v1.0.int8.onnx", "voices-v1.0.bin")
for text, voice, h in missing:
    audio, rate = k.create(text.lstrip(". "), voice=voice, speed=0.92, lang="en-us")
    sf.write("tmp.wav", audio, rate)
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", "tmp.wav", "-af", "apad=pad_dur=0.15",
                    "-ac", "1", "-ar", "24000", "-b:a", "40k", os.path.join(CLIPS, h + ".mp3")], check=True)
    print("녹음:", text)
