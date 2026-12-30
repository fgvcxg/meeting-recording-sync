# 회의녹음 동기화 (Meeting Recording Sync)

삼성 갤럭시의 기본 음성 녹음 앱에서 저장한 일반 녹음 중 사용자가 승인한 것만 자신의 Google Drive로 복사하는 Android 앱입니다. **승인 전에 원음은 읽거나 업로드하지 않습니다.** 이 앱 자체는 회의록을 작성하거나 음성을 전사하지 않습니다. 별도의 승인 담당자(사람 또는 개인 비서)가 작성 여부를 확인하고, 승인된 음성만 이후 회의록 작업에 활용하는 방식입니다.

현재 소스 릴리스: **v1.0.3** (versionCode 4). Android 8.0(API 26) 이상, 대상 SDK 35.

## 작동 방식

```text
삼성 음성 녹음
   ↓ 새 파일의 메타데이터 확인 (파일명 / 수정 시각 / 크기)
내 Google Drive 비공개 "회의 녹음" 폴더
   ↓ 작은 pending.json 파일만 생성
사용자가 해당 녹음을 명확히 승인 또는 거절
   ↓ 같은 검토 파일의 이름만 approved / skipped로 변경
앱이 다음 동기화 때 정확한 파일 ID, 내용, 승인 상태 및 녹음 정보 확인
   ├─ 승인 → 해당 원음 1개만 업로드, 완료 표시
   └─ 거절 → 음성 읽기 및 업로드 없음
```

- 통화 녹음 및 그 하위 폴더는 제외합니다. 일반 녹음의 특정 SAF 폴더에 대한 읽기 권한만 사용합니다.
- 기본값은 연결 이후 새 녹음이며, 이전 녹음은 하나씩 명시적으로 확인 요청할 수 있습니다.
- 자동 동기화는 Android JobScheduler의 약 15분 간격입니다. 녹음 종료 직후가 아닌 파일 수정 시각이 적어도 2분 지난 후 확인 대상이 됩니다.
- Wi-Fi 및 모바일 데이터 사용을 허용하며, 필요시 Wi-Fi 전용 모드를 설정할 수 있습니다.
- 파일 ID, 크기, 부모 폴더 및 기록을 검증하여 중복 업로드를 방지합니다. 원본 삭제·이동 또는 기존 Drive 음성 파일 덮어쓰기를 하지 않습니다.

## 설치와 Google Drive 설정

이 릴리스는 **소스 코드**입니다. 공유 설치 APK, 개발자의 개인 서명 키, Google Cloud 프로젝트 자격증명은 포함하지 않습니다. 각 사용자가 자체 서명 및 Google OAuth Android 클라이언트를 준비해야 합니다.

### 1. 빌드

- Android Studio 또는 Android SDK Platform 35 / Build Tools 35.0.0.
- JDK 17 이상, Gradle Wrapper 8.13. Android Gradle Plugin 8.9.3, Google Play Services Auth 21.4.0.
- Android SDK 경로는 Android Studio, `ANDROID_HOME`, 또는 개인 로컬의 `local.properties`를 사용합니다. 이 파일을 저장소에 커밋하지 마세요.

저장소 루트에서 실행합니다.

```sh
./gradlew :app:assembleDebug
./gradlew :app:signingReport
```

Windows에서는 `gradlew.bat`를 사용합니다. 결과: `app/build/outputs/apk/debug/app-debug.apk`. 디버그 APK는 개발용으로, 각 개발 컴퓨터의 디버그 키로 서명됩니다. `signingReport`에서 해당 debug variant의 SHA-1을 확인합니다.

장기 사용 APK를 만들려면:

```sh
./gradlew :app:assembleRelease
```

결과는 `app/build/outputs/apk/release/app-release-unsigned.apk`입니다. Android Studio의 Generate Signed Bundle / APK 메뉴 또는 SDK의 `zipalign` 및 `apksigner`를 사용하여 **자신의** 키로 서명하세요. 서명 키와 비밀번호는 저장소, 코드, APK에 포함하지 마세요. `apksigner verify --print-certs <서명된 APK>` 명령으로 인증서 SHA-1과 서명을 확인할 수 있습니다. 기존 설치본과 다른 인증서로 서명하면 Android에서 덮어쓰는 업데이트로 설치할 수 없습니다.

### 2. Google OAuth Android 클라이언트 준비

1. [Google Cloud Console](https://console.cloud.google.com/)에서 본인의 프로젝트를 만들고 Google Drive API를 활성화합니다.
2. Google Auth Platform의 Branding/Audience/Data Access에서 앱 이름, 지원 연락처, 이용 대상 등을 설정합니다. 개인·테스트 용도라면 적용되는 경우 본인의 Google 계정을 테스트 사용자로 등록합니다.
3. 요청 범위는 `https://www.googleapis.com/auth/drive.file`입니다. 전체 드라이브 접근 권한을 요청할 필요가 없습니다.
4. OAuth 클라이언트 유형 **Android**를 만들고 빌드한 APK의 애플리케이션 ID `com.junho.recordingsync`와 **해당 APK의 실제 서명 인증서 SHA-1**을 입력합니다. 이 클라이언트는 Google Play Services가 앱 패키지와 서명을 확인하는 데 사용됩니다. 예전 설치본을 업데이트해야 할 때에는 기존 개인 서명 키와 package ID를 직접 유지하세요.
5. 코드에는 OAuth client secret, API key 또는 사용자의 이메일을 삽입하지 않습니다. 계정은 앱에서 선택하고 Google Play Services가 승인을 진행합니다. 회사 정책/테스트 계정 제한/동의 화면 설정 등에 따라 추가 승인 또는 재승인이 필요할 수 있습니다.

공식 도움말:
- [Google Play Services 클라이언트 인증과 서명 인증서 SHA-1](https://developers.google.com/android/guides/client-auth)
- [OAuth 동의 화면 설정](https://developers.google.com/workspace/guides/configure-oauth-consent)
- [Google Drive API 권한 범위](https://developers.google.com/workspace/drive/api/guides/api-specific-auth)
- [Android AuthorizationClient](https://developers.google.com/android/reference/com/google/android/gms/auth/api/identity/AuthorizationClient)

### 3. 휴대폰에서 사용

1. 본인이 서명한 APK를 설치하고 앱을 엽니다.
2. 일반 녹음 폴더를 선택합니다: 내장 메모리 → `Recordings/Voice Recorder` (일부 기기에는 내장 메모리 → `Voice Recorder`).
3. 휴대전화에 로그인한 본인의 Google 계정을 입력하고 Drive 연결을 승인합니다. 앱이 만든 비공개 "회의 녹음" 폴더를 확인합니다.
4. 자동 동기화를 시작합니다. 새 녹음을 만들거나 과거 녹음을 한 개 선택해 확인을 요청합니다.
5. 승인 방법은 아래 검토 프로토콜을 따릅니다. 별도 개인 비서 없이도 Drive 앱에서 해당 녹음에 대한 JSON의 이름을 직접 바꿀 수 있습니다.
6. 배터리 설정에서 앱을 절전/초절전 대상에서 제외하면 지연을 줄일 수 있습니다. 강제 종료하면 자동 동기화가 중단될 수 있습니다.

v1.0.2에서 업데이트하면 기존 자동 동기화는 안전을 위해 중지되며 이전 녹음의 자동 일괄 업로드를 방지합니다. 설정과 권한 및 기존 완료 기록은 유지하고, 앱에서 자동 동기화를 다시 시작하세요.

## 검토 및 승인 프로토콜 (v1.0.3)

앱은 직접 연결된 비공개 Drive 폴더 안에서 자신이 만든 작은 JSON 파일만 확인합니다. 파일 ID와 상태 이름을 정확하게 사용해야 합니다.

- 처음: `recording-review-<opaque>-pending.json`
- 승인: `recording-review-<opaque>-approved.json`
- 거절: `recording-review-<opaque>-skipped.json`
- 앱이 완료 후 변경: `recording-review-<opaque>-uploaded-<audioDriveId>.json`

여기서 opaque는 32자리 소문자 16진 난수입니다. 예시 데이터 (실제 개인 기록 아님):

```json
{
  "schema": "recording-review-v1",
  "reviewId": "0123456789abcdef0123456789abcdef",
  "displayName": "sample.m4a",
  "recordedAtEpochMs": 1234567890000,
  "sizeBytes": 12345
}
```

`recordedAtEpochMs`는 파일의 마지막 수정 시각이지 정확한 녹음 시작/종료 시각은 아닙니다. 녹음 길이, 음성 데이터, 로컬 경로는 전송하지 않습니다.

승인 담당자는 해당 비공개 폴더 안의 **같은 Drive 파일 ID**의 이름만 바꿉니다. JSON 내용, 부모 폴더, 공유 권한은 변경하지 않습니다. 선별·승인 여부가 불명확하면 이름을 변경하지 않고, 거절한 파일을 승인 상태로 되돌리지 않습니다.

앱은 로컬에 영구 저장한 검토 파일의 ID, 앱 전용 속성, 정확한 JSON 원문, 계정·폴더, 로컬 파일 ID/파일명/크기/수정시각 및 안정화 검사를 재검증합니다. 승인 상태가 확인되지 않으면 원음을 읽지 않습니다. 승인 이후 업로드 중단 시 다음 실행에서 재검증 후 재시도합니다. 완료된 원음은 suffix의 실제 Drive ID로 확인할 수 있습니다. 이 파일이 같은 비공개 폴더에 있고 승인 이력 및 크기가 맞는지 확인한 뒤 회의록 작업에 사용하세요.

## 개인정보 및 한계

- 승인 전에 파일명·파일 수정시각·크기는 Google Drive로 전송됩니다. 파일명 자체에 개인 정보 또는 기밀 정보가 있을 수 있으니 유의하십시오.
- 구글 OAuth 액세스 토큰은 Google Play Services로부터 실행 시 얻고, 저장소나 소스, 승인 JSON에 포함하지 않습니다. 앱은 원본에 대해 읽기 권한만 사용합니다.
- 비공개 폴더 공유 상태/파일 위치/승인 데이터의 변경이나 불일치가 감지되면 원음 전송을 중지합니다. 단, 공격자가 파일 내용만 바꾸고 이름·크기·수정시각까지 보존하는 특수 상황은 승인 이전 원음 해시를 읽지 않으므로 검출하지 못합니다.
- Google Drive 저장 용량과 API 사용량 제한이 적용됩니다. 개인 정보/회사 정보 보안, 녹음 및 회의록 처리에 대한 참여자 동의가 필요합니다.
- 승인 담당자 또는 회의록 전사 서비스는 별도입니다. 앱은 외부 전사 API나 원격 서버를 기본으로 사용하지 않습니다.
- Android 절전, 기기 제조사 정책, 계정/권한, 인터넷 연결에 따라 실행이 지연되거나 재승인이 필요할 수 있습니다.

## 개발 검증 방법

```sh
./gradlew :app:assembleRelease
mkdir -p test-out
javac -d test-out app/src/main/java/com/junho/recordingsync/Policy.java app/src/main/java/com/junho/recordingsync/ReviewPolicy.java tests/PolicyTest.java tests/ReviewPolicyTest.java
java -cp test-out com.junho.recordingsync.PolicyTest
java -cp test-out com.junho.recordingsync.ReviewPolicyTest
```

v1.0.3 개발 당시 release build, 필수 lint, 39개 정책 및 13개 검토 정책 검사가 통과했습니다. 실제 기기에서의 승인·Google Drive 업로드 동작은 각 사용자의 환경에서 아래 검증 절차를 수행하세요.

1. 짧은 일반 녹음 A를 기록하고 2분 뒤 동기화: pending JSON만 존재하고 A 원음은 없어야 합니다.
2. A의 검토 파일을 skipped로 변경: 다시 동기화해도 A 원음이 없어야 합니다.
3. 일반 녹음 B를 기록하고 pending 확인: B를 명시 승인하고 approved로 바꾼 뒤 동기화: B 원음 1개와 uploaded 표시를 확인합니다.
4. 다시 동기화해도 중복 파일이 생기지 않습니다. 잘못된 이름/내용/폴더 및 파일 정보가 변경된 경우 전송하지 않는지 테스트합니다.

### 릴리스 기록

- v1.0.3: 원음 자동 업로드 제거, 검토 JSON과 승인 상태 기반 전송, 안전한 업데이트 마이그레이션.
- v1.0.2: 직접 파일 선택 및 진단 상태 개선.
- v1.0.1: 모바일 데이터 기본 허용 및 예약 조건 갱신.

이 저장소에는 별도 라이선스 파일을 포함하지 않았습니다. 소스 공개는 별도 소프트웨어 라이선스 부여를 의미하지 않습니다.
