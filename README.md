# 생존영어 위젯 (Android)

홈 화면 위젯에서 한국어 상황을 보고 속으로 영어로 말한 뒤 표현을 확인합니다. 앱 아이콘을 누르면 전체 연습 페이지(고르기·카드·듣기)가 열립니다.

- 이 브랜치(`survival-widget`)는 dashboard 사이트(main)와 별개입니다.
- **내용(문제·카드·녹음)**: `content` 폴더가 원본입니다. 고쳐서 올리면 설치된 앱이 알아서 받아옵니다. 형식은 `content/README.md`.
- **기능(화면, 버튼)**: `app` 폴더. 올리면 GitHub Actions가 설치 파일을 만들어 `survival-widget-latest` 릴리스에 올리고, 폰에서 다시 설치해야 반영됩니다.
- 앱 화면(아이콘을 눌러 여는 전체 연습 페이지)은 `app/src/main/assets/index.html` 이며 내용이 따로 들어 있어 재설치해야 바뀝니다.

## 웹 버전
같은 연습 페이지를 설치 없이 여는 웹 버전이 `main` 브랜치의 `survival/` 폴더에 있습니다 (대시보드 사이트 주소 뒤에 `/survival/`).
- 페이지 원본은 이 브랜치의 `app/src/main/assets/index.html` 입니다. 화면을 고치면 그 파일을 `main` 의 `survival/index.html` 에도 그대로 복사해 올립니다.
- 내용(문제·카드·녹음)은 웹도 이 브랜치의 `content` 폴더를 직접 읽습니다. 따로 올릴 필요가 없습니다.
