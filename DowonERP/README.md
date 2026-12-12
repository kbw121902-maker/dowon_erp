# 도원에스디 ERP 안드로이드 앱

`https://erp-fish.vercel.app/login` 을 앱 화면으로 여는 안드로이드 앱입니다. (안드로이드 10 이상)

## 들어 있는 기능
- 앱을 열면 ERP 로그인 화면이 바로 나와요. 한 번 로그인하면 상태가 유지돼요.
- ERP 안의 페이지는 앱 안에서 열리고, 외부 링크·전화·메일은 휴대폰의 다른 앱으로 열려요.
- 휴대폰 뒤로가기 버튼을 누르면 이전 페이지로 돌아가요.
- 파일 업로드(사진, 문서)와 다운로드(엑셀 내보내기 등)를 지원해요. 받은 파일은 휴대폰의 "다운로드" 폴더에 저장돼요.
- 인터넷이 끊기면 "다시 시도" 화면이 나와요.
- 웹 쪽에서 앱 접속을 구분할 수 있도록 User-Agent에 `DowonERPApp/버전` 표시가 붙어요.

---

## 방법 A. GitHub로 APK 만들기 (프로그램 설치 필요 없음, 추천)

1. **GitHub 저장소 만들기**
   github.com에 로그인 → 오른쪽 위 `+` → New repository → 이름 예: `dowon-erp-app` → **Private** 선택 → Create.
2. **파일 올리기**
   저장소 화면에서 "uploading an existing file"을 누르고, 이 폴더 안의 내용을 통째로 끌어다 놓은 뒤 Commit 해요.
   ⚠ `.github` 폴더처럼 점(.)으로 시작하는 폴더도 꼭 함께 올라가야 해요. 보이지 않으면 GitHub Desktop 프로그램으로 올리는 게 확실해요.
3. **서명 키 등록** (직원 배포용이라면 필수)
   저장소 → Settings → Secrets and variables → Actions → New repository secret 에서 두 개를 등록해요.
   값은 따로 받은 `서명키_정보.txt` 파일에 있어요.
   - `KEYSTORE_PASSWORD`
   - `KEYSTORE_BASE64`
4. **APK 만들기**
   저장소 → Actions 탭 → "APK 만들기" → Run workflow. 5분 정도 지나서 초록색 체크가 뜨면 들어가서
   아래쪽 Artifacts의 `DowonERP-apk`를 내려받아요. 압축을 풀면 `app-release.apk`가 나와요.

> 서명 키를 등록하지 않으면 테스트용 `app-debug.apk`가 만들어져요. 테스트는 할 수 있지만,
> 빌드할 때마다 서명이 달라져서 업데이트 설치가 안 되니 직원 배포에는 쓰지 마세요.

## 방법 B. 내 PC에서 Android Studio로 만들기

1. Android Studio를 설치하고 이 폴더를 엽니다(File → Open).
2. 메뉴 Build → Generate Signed App Bundle or APK → **APK** 선택.
3. Key store path에 `dowon-erp-release.jks`를 고르고, 비밀번호와 별칭(`dowon-erp`)을 `서명키_정보.txt`대로 입력해요.
4. **release**를 선택하고 Create를 누르면 `app/release/app-release.apk`가 생겨요.

---

## 직원에게 배포하기
1. APK 파일을 사내 메신저, 이메일, 구글 드라이브 등으로 공유해요.
2. 직원이 휴대폰에서 파일을 누르면 "출처를 알 수 없는 앱 설치" 허용을 물어봐요. 허용하고 설치하면 돼요.
3. Play 프로텍트 경고가 뜨면 "세부정보 → 무시하고 설치"를 누르면 돼요. 스토어를 거치지 않은 앱이라 뜨는 일반적인 경고예요.

## 업데이트할 때
- ERP 웹사이트를 고치면 **앱은 다시 배포할 필요가 없어요.** 앱은 웹 화면을 보여주기만 하거든요.
- 앱 자체(아이콘, 이름, 주소 등)를 바꿀 때만 `app/build.gradle`의 `versionCode`를 1 올리고
  (`versionName`도 예: 1.0.1) 다시 빌드해서 배포하면 돼요. 같은 서명 키로 만들어야 덮어쓰기 설치가 돼요.

## 바꾸고 싶을 때 고칠 곳
| 바꿀 것 | 파일 |
|---|---|
| 시작 주소, 앱 안에서 열 도메인 | `app/build.gradle` 의 `START_URL`, `APP_HOST` |
| 앱 이름 | `app/src/main/res/values/strings.xml` |
| 아이콘 색 | `app/src/main/res/values/colors.xml` 의 `icon_bg` |
| 아이콘 모양 | `app/src/main/res/drawable/ic_launcher_foreground.xml` (Android Studio의 Image Asset 도구로 로고 이미지를 넣을 수도 있어요) |
