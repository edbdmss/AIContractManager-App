<div align="center">

<h1>계약의 모든것&nbsp; <img src="logo.jpeg" width="48" height="48" alt="계약의 모든것 로고" /></h1>

생활 계약과 구독 정보를 한곳에서 관리하고, 계약서 분석과 AI 챗봇으로 주요 조건을 쉽게 확인할 수 있도록 돕는 서비스입니다.

[![계약의 모든것 시연 영상](https://img.youtube.com/vi/dtNPPU9tkbw/hqdefault.jpg)](https://youtube.com/shorts/dtNPPU9tkbw?feature=share)

▷ 시연 영상 
</div>

## 서비스 소개

- 계약서 파일을 등록하고 AI 분석 결과에서 주요 계약 조건과 위험 조항을 확인합니다.
- 계약서가 없는 구독 서비스는 이름, 금액, 다음 결제일을 입력해 관리합니다.
- 결제 감지로 생성된 구독 등록 제안을 확인하고, 정보를 수정해 등록할 수 있습니다.
- 계약 일정과 알림, 월 지출 대시보드, 계약·구독 정보를 바탕으로 답하는 AI 챗봇을 제공합니다.

## 관련 저장소

| 저장소 | 설명 |
|---|---|
| [AIContractManager-App](https://github.com/edbdmss/AIContractManager-App) | React Native · Expo 모바일 애플리케이션 |
| [AIContractManager-BE](https://github.com/edbdmss/AIContractManager-BE) | Spring Boot API와 Python AI 서버 |

## 주요 기능

| 기능 | 설명 |
|---|---|
| 로그인 | 카카오·네이버 로그인과 토큰 기반 사용자 인증 |
| 계약·구독 | 계약 직접 등록, 구독 등록, 조회·수정·삭제 |
| 문서 분석 | 계약서 업로드, AI 분석 요청 및 결과 확인 |
| 결제 감지 제안 | 결제 감지로 생성된 구독 제안 검토 및 등록 |
| 일정·알림 | 계약 일정, 알림 목록과 수신 설정 관리 |
| 대시보드 | 월별 일정과 지출 현황 확인 |
| AI 챗봇 | 계약 문맥 및 지원되는 법률·구독 정책 자료 기반 질의응답 |

## 기술 스택

### Backend

![Java](https://img.shields.io/badge/Java-17-ED8B00?logo=openjdk&logoColor=white&style=flat-square) ![Spring Boot](https://img.shields.io/badge/Spring_Boot-3.4.5-6DB33F?logo=springboot&logoColor=white&style=flat-square) ![Maven](https://img.shields.io/badge/Maven-C71A36?logo=apachemaven&logoColor=white&style=flat-square) ![MySQL](https://img.shields.io/badge/MySQL-8.0-4479A1?logo=mysql&logoColor=white&style=flat-square) ![Flyway](https://img.shields.io/badge/Flyway-CC0200?logo=flyway&logoColor=white&style=flat-square)

- Spring Boot Web, Validation, Security
- JDBC 기반 데이터 접근
- MySQL 8.0 및 Flyway 데이터베이스 마이그레이션
- JJWT 기반 JWT 처리
- Firebase Admin SDK 기반 FCM 푸시 발송 연동

### AI

![Python](https://img.shields.io/badge/Python-3-3776AB?logo=python&logoColor=white&style=flat-square) ![FastAPI](https://img.shields.io/badge/FastAPI-009688?logo=fastapi&logoColor=white&style=flat-square) ![Gemini](https://img.shields.io/badge/Google_Gemini-8E75B2?logo=googlegemini&logoColor=white&style=flat-square)

- FastAPI와 Uvicorn 기반 AI API
- PyMuPDF를 활용한 PDF 텍스트 처리
- 정규식·문맥 기반 개인정보 마스킹
- Gemini API 기반 계약 정보 구조화 및 챗봇 답변 생성
- 법률 자료와 구독 정책 데이터 검색을 챗봇 응답에 활용

### Mobile

![React Native](https://img.shields.io/badge/React_Native-20232A?logo=react&logoColor=61DAFB&style=flat-square) ![Expo](https://img.shields.io/badge/Expo-000020?logo=expo&logoColor=white&style=flat-square) ![TypeScript](https://img.shields.io/badge/TypeScript-3178C6?logo=typescript&logoColor=white&style=flat-square)

- React Native · Expo · TypeScript
- Android 앱 중심 사용자 화면 및 API 연동

### Infrastructure · CI/CD

![Docker](https://img.shields.io/badge/Docker-2496ED?logo=docker&logoColor=white&style=flat-square) ![NHN Cloud](https://img.shields.io/badge/NHN_Cloud-00A5B5?style=flat-square) ![GitHub Actions](https://img.shields.io/badge/GitHub_Actions-2088FF?logo=githubactions&logoColor=white&style=flat-square) ![GHCR](https://img.shields.io/badge/GHCR-181717?logo=github&logoColor=white&style=flat-square)

- Docker 및 Docker Compose 기반 컨테이너 실행
- NHN Cloud Ubuntu 인스턴스 배포 환경
- GitHub Actions 이미지 빌드·배포 자동화와 GitHub Container Registry 이미지 저장
- 가비아 DNS와 Caddy HTTPS 리버스 프록시 구성

---

## 로컬 실행

### 사전 준비

- Node.js 및 npm
- Android Studio와 Android SDK (Android 에뮬레이터 사용 시)

### 설치 및 시작

```sh
cd mobile
npm ci
npm run start
```

Android 에뮬레이터에서 실행할 때는 다음 명령을 사용합니다.

```sh
npm run android
```

웹 개발 화면은 아래 명령으로 실행할 수 있습니다.

```sh
npm run web
```

API 주소, OAuth callback, 기기별 설정은 [`mobile/README.md`](mobile/README.md), [`mobile/ANDROID.md`](mobile/ANDROID.md), `mobile/.env.example`을 참고하세요. 실제 로그인과 데이터 조회에는 실행 중인 백엔드 서버 및 OAuth 제공자 설정이 필요합니다.

---
## CI/CD 및 브랜치 전략


| 브랜치 | 설명 |
|---|---|
| `main` | 프로덕션 기준 브랜치. PR 검토와 CI 확인 후 병합합니다. |
| `feature/{이름}/{기능}` | 기능 개발 브랜치 (예: `feature/yueun/AIChatbot`) |
| `fix/{이름}/{기능}` | 버그 수정 브랜치 (예: `fix/yueun/db-backup`) |
