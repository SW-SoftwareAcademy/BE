# JOGAKBO (조각보)
**국경을 넘어, 만들고 싶은 작가와 갖고 싶은 팬을 잇다**
 
K-크리에이터와 해외 팬을 위한 양방향 굿즈 공동제작 플랫폼
 
2026.10.05 ~ 2026.12.10 · Team 예의주시후
 
[랜딩페이지](https://jogakbo-landing.vercel.app/) · [GitLab (Frontend / Web3)](https://gitlab.com/jogakbo)
 
<br/>
 
### 프로젝트 수상 내역
**[헥토그룹 & 서경SW아카데미 프로젝트 성과 발표회] 골드상(1등상) 수상**
 
<br/>
 
### 프로젝트 요약
 
**해결하고자 하는 문제**
> 작가는 예상 판매량을 모른 채 제작비를 부담하고, 해외 팬은 **굿즈를 받기 전에 결제**해야 합니다.
 
> SNS 공동구매는 모집, 입금 확인, 발송, 환불까지 **운영자 한 사람**이 직접 처리합니다.
 
**서비스 개요**
> **조각보**는 해외 팬의 수요를 제작 전에 확인해 작가의 재고 부담을 줄이고,
> 결제금을 스마트 계약에 예치해 **팬의 돈을 보호하는** 굿즈 공동제작 플랫폼입니다.
 
`수요 확인` → `참여 신청 · 결제` → `제작 · 정산`
 
**주요 기능**
- [x] 작가와 팬 양방향 굿즈 제안, 국가별 수요조사
- [x] AI 기획 도우미 **조각비책**: 판매 국가, 가격, 제작 수량 제안 (근거와 출처 제공)
- [x] 공동제작 참여, 대기자 자동 전환, 미결제 관리
- [x] 같은 나라 팬끼리 묶음 배송으로 국제 배송비 절감
- [x] USDC 에스크로 안전결제와 카드 결제, 주문별 정산 및 환불
- [x] 앱 내 지갑 생성과 PIN 결제 승인, 탑승권 NFT
- [x] AI 자동 번역(한/영/일)과 통화 환산
 
<br/>
 
**핵심 구현**
 
| 영역 | 내용 |
|---|---|
| AI 분석 | 공공데이터를 사전 가공하고 규칙으로 수치를 선별, 입력 검증부터 결과 검증까지 5단계 처리 |
| 동시성 | MySQL 행 잠금과 UNIQUE 제약으로 순번 중복 및 정원 초과 방지 |
| 안전결제 | Solidity 에스크로 계약(`JogakboEscrow`), Base Sepolia 테스트넷 |
| 비동기 번역 | 원문 저장과 번역을 분리하고 MySQL 작업 큐로 처리, 실패 시 재시도 |
 
<br/>
 
## 서비스 소개
 
<img src="docs/readme/s-01.jpg" width="100%" alt="조각보 발표자료 1" />
<img src="docs/readme/s-02.jpg" width="100%" alt="조각보 발표자료 2" />
<img src="docs/readme/s-03.jpg" width="100%" alt="조각보 발표자료 3" />
<img src="docs/readme/s-04.jpg" width="100%" alt="조각보 발표자료 4" />
<img src="docs/readme/s-05.jpg" width="100%" alt="조각보 발표자료 5" />
<img src="docs/readme/s-06.jpg" width="100%" alt="조각보 발표자료 6" />
<img src="docs/readme/s-07.jpg" width="100%" alt="조각보 발표자료 7" />
<img src="docs/readme/s-08.jpg" width="100%" alt="조각보 발표자료 8" />
<img src="docs/readme/s-09.jpg" width="100%" alt="조각보 발표자료 9" />
<img src="docs/readme/s-10.jpg" width="100%" alt="조각보 발표자료 10" />
<img src="docs/readme/s-11.jpg" width="100%" alt="조각보 발표자료 11" />
<img src="docs/readme/s-12.jpg" width="100%" alt="조각보 발표자료 12" />
<img src="docs/readme/s-13.jpg" width="100%" alt="조각보 발표자료 13" />
<img src="docs/readme/s-14.jpg" width="100%" alt="조각보 발표자료 14" />
<img src="docs/readme/s-15.jpg" width="100%" alt="조각보 발표자료 15" />
<img src="docs/readme/s-16.jpg" width="100%" alt="조각보 발표자료 16" />
<img src="docs/readme/s-17.jpg" width="100%" alt="조각보 발표자료 17" />
<img src="docs/readme/s-18.jpg" width="100%" alt="조각보 발표자료 18" />
<img src="docs/readme/s-19.jpg" width="100%" alt="조각보 발표자료 19" />
<img src="docs/readme/s-20.jpg" width="100%" alt="조각보 발표자료 20" />
<img src="docs/readme/s-21.jpg" width="100%" alt="조각보 발표자료 21" />
<img src="docs/readme/s-22.jpg" width="100%" alt="조각보 발표자료 22" />
<img src="docs/readme/s-23.jpg" width="100%" alt="조각보 발표자료 23" />
<img src="docs/readme/s-24.jpg" width="100%" alt="조각보 발표자료 24" />
<img src="docs/readme/s-25.jpg" width="100%" alt="조각보 발표자료 25" />
<img src="docs/readme/s-26.jpg" width="100%" alt="조각보 발표자료 26" />
 
<br/>
 
## Contributors
 
| BE · AI Developer | DE · FE · WEB3 Developer |
|:---:|:---:|
| [최예윤](https://github.com/yeyun0423) | [장서후](https://github.com/SoWho-J) |
| <img src="https://avatars.githubusercontent.com/yeyun0423" width="150" /> | <img src="https://avatars.githubusercontent.com/SoWho-J" width="150" /> |
 
<br/>
 
## Tech Stack
 
### Environment
![IntelliJ IDEA](https://img.shields.io/badge/IntelliJ%20IDEA-000000?style=for-the-badge&logo=intellijidea&logoColor=white)
![Git](https://img.shields.io/badge/Git-F05032?style=for-the-badge&logo=git&logoColor=white)
![GitHub](https://img.shields.io/badge/GitHub-181717?style=for-the-badge&logo=github&logoColor=white)
![GitLab](https://img.shields.io/badge/GitLab-FC6D26?style=for-the-badge&logo=gitlab&logoColor=white)
 
### Frontend
![React Native](https://img.shields.io/badge/React%20Native-20232A?style=for-the-badge&logo=react&logoColor=61DAFB)
![React](https://img.shields.io/badge/React-20232A?style=for-the-badge&logo=react&logoColor=61DAFB)
 
### Backend
![Java 21](https://img.shields.io/badge/Java%2021-007396?style=for-the-badge&logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-6DB33F?style=for-the-badge&logo=springboot&logoColor=white)
![Spring Security](https://img.shields.io/badge/Spring%20Security-6DB33F?style=for-the-badge&logo=springsecurity&logoColor=white)
![MySQL](https://img.shields.io/badge/MySQL-4479A1?style=for-the-badge&logo=mysql&logoColor=white)
![Swagger](https://img.shields.io/badge/Swagger-85EA2D?style=for-the-badge&logo=swagger&logoColor=black)
 
### Web3
![Solidity](https://img.shields.io/badge/Solidity-363636?style=for-the-badge&logo=solidity&logoColor=white)
![OpenZeppelin](https://img.shields.io/badge/OpenZeppelin-4E5EE4?style=for-the-badge&logo=openzeppelin&logoColor=white)
![Hardhat](https://img.shields.io/badge/Hardhat-FFF100?style=for-the-badge&logo=ethereum&logoColor=black)
![Base Sepolia](https://img.shields.io/badge/Base%20Sepolia-0052FF?style=for-the-badge&logo=coinbase&logoColor=white)
![USDC](https://img.shields.io/badge/USDC-2775CA?style=for-the-badge&logo=circle&logoColor=white)
 
### Infra
![Docker](https://img.shields.io/badge/Docker-2496ED?style=for-the-badge&logo=docker&logoColor=white)
![Nginx](https://img.shields.io/badge/Nginx-009639?style=for-the-badge&logo=nginx&logoColor=white)
![GitHub Actions](https://img.shields.io/badge/GitHub%20Actions-2088FF?style=for-the-badge&logo=githubactions&logoColor=white)
![KT Cloud](https://img.shields.io/badge/KT%20Cloud-E4002B?style=for-the-badge&logo=icloud&logoColor=white)
![AWS S3](https://img.shields.io/badge/AWS%20S3-569A31?style=for-the-badge&logo=amazons3&logoColor=white)
 
### AI / Data
![OpenAI](https://img.shields.io/badge/OpenAI-412991?style=for-the-badge&logo=openai&logoColor=white)
![Python](https://img.shields.io/badge/Python-3776AB?style=for-the-badge&logo=python&logoColor=white)
 
### External APIs
![Google](https://img.shields.io/badge/Google-4285F4?style=for-the-badge&logo=google&logoColor=white)
![Circle](https://img.shields.io/badge/Circle-2775CA?style=for-the-badge&logo=circle&logoColor=white)
![PortOne](https://img.shields.io/badge/PortOne-FC6B2D?style=for-the-badge&logo=creditcard&logoColor=white)
![Eximbay](https://img.shields.io/badge/Eximbay-0046FF?style=for-the-badge&logo=creditcard&logoColor=white)
![Firebase FCM](https://img.shields.io/badge/Firebase%20FCM-DD2C00?style=for-the-badge&logo=firebase&logoColor=white)
 
<br/>
 
# jogakbo-be
 
## 로컬 실행
 
JDK 21과 Docker가 필요합니다.
 
```bash
export DB_USERNAME=jogakbo DB_PASSWORD=<비밀번호> MYSQL_ROOT_PASSWORD=<루트 비밀번호>
docker compose up -d   # MySQL, Mailpit
./gradlew bootRun      # 기본 dev 프로필
```
 
- Swagger UI: http://localhost:8080/swagger-ui.html
- Mailpit: http://localhost:8025
- OpenAI, 결제, Web3 기능은 별도 환경변수가 필요합니다. (`src/main/resources/application.yml` 참고)
- 조각비책 데이터 가공: [data-processor](data-processor/README.md)
 
## 프로젝트 구조
 
```
src/main/java/com/jogakbo/
├─ domain/     auth, member, artist, project, participation, goodsanalysis,
│              web3, settlement, translation 등 도메인별 패키지
└─ global/     공통 설정, 예외 처리
data-processor/  조각비책 공공데이터 가공 (Python)
```
 
## Git Convention
 
- **Start:** 프로젝트 시작
- **Feat:** 새로운 기능 추가
- **Fix:** 버그 수정
- **Refactor:** 코드 리팩토링
- **Test:** 테스트 추가 및 수정
- **Docs:** 문서 수정
 
**Branch Convention**
 
- `main`: 배포 브랜치 (push 시 자동 배포)
- `develop`: 개발 통합 브랜치
- `feat/{description}`: 기능 개발
- `fix/{description}`: 버그 수정
 
