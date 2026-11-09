# Auth 구현 및 연동 안내

기준: [Notion API 명세](https://app.notion.com/p/API-4102e7dd548480bfac6df9997746c8e4)의 Auth 최종 17행, 2026-11-09 조회. 구현 이력 하위 페이지는 목표 계약으로 사용하지 않았다. 별도 [설계안.작가] 도메인은 제외했다. Auth 자체에 정의된 FAN/ARTIST 가입과 관리자 로그인은 포함한다.

## 구현 범위

Auth API는 AuthController 하나에서 제공합니다. Swagger의 Auth 태그 아래에 각 API의 한글 제목과 간단한 설명을 표시합니다.

모든 경로의 접두사는 `/api/v1/auth`다.

| 기능 묶음 | Method / Path | 구현 커밋 |
| --- | --- | --- |
| 로그인·세션 | POST /login, /admin/login, /tokens/refresh, /logout | c12ce5d |
| 가입 전 조회 | GET /terms, /check-email, /check-nickname, /check-artist-name | fda2781 |
| 이메일 인증·가입 | POST /email-verifications, /email-verifications/confirm, /signup | 5bba0b6 |
| Google 분기·가입·취소 | POST /google, /google/signup, /google/signup/cancel | d7ed948 |
| 비밀번호 재설정 | POST /password-reset-requests, /password-reset-tokens/verify, /password-resets | 958347f |
| MySQL 동시성 보완 | 갱신·로그아웃·전체 폐기·비밀번호 재설정 잠금 조회 | 3f47ead |

## 변경된 계약

- 가입 성공은 HTTP 201과 AUTH_SIGNUP_SUCCESS를 유지하며 공통 세션을 반환한다. member는 memberId/email/memberType/displayName/role/artistStatus를 포함한다.
- 이메일 확인 응답의 verificationToken은 해당 이메일·최신 인증 기록에 묶인다. 발송 후 5분이 지나면 만료되고, 재확인 시 이전 증명을 대체한다. 가입 성공 시 증명을 소모한다. 인증번호가 5회 틀리면 해당 기록과 기존 증명을 무효화한다. 실패 횟수는 인증 실패 응답에도 저장한다.
- 인증메일은 이메일별 60초 쿨다운과 1시간 창의 성공 발송 5회 제한을 적용한다. 이메일별 DB 행을 잠가 동시 최초 발송도 직렬화한다. 제한은 AUTH429_02와 Retry-After로 응답하며, 재발송으로 실패 제한을 무제한 우회할 수 없다. 발송 실패는 횟수에 넣지 않는다.
- FAN은 nickname·ageGroup 필수, artistName 불가. ARTIST는 artistName 필수, nickname·ageGroup 불가. 공개 가입 권한은 USER다.
- 이름은 NFC·trim 후 검증하며 영문 대소문자를 무시한다. FAN과 ARTIST 이름의 중복 범위를 분리한다. 최종 저장의 DB 충돌도 409로 반환한다.
- Google 신규 인증은 SIGNUP_REQUIRED와 10분 가입 토큰만 반환한다. 최종 가입 완료 전에는 회원·일반 세션·약관 동의를 만들지 않는다. 기존 회원은 LOGIN_SUCCESS와 session을 반환한다. 임시 토큰 취소는 멱등적이다.
- 액세스 30분, 회전 리프레시 14일. DB에는 비밀 토큰의 SHA-256 해시만 저장한다. 리프레시 재사용은 해당 계열 전체를 폐기한다. 로그아웃은 해당 기기만 폐기한다.
- 액세스 JWT의 sid와 현재 DB 세션·회원 상태·권한을 보호 API마다 검사한다. 이전 sid 없는 JWT는 사용할 수 없으므로 배포 시 다시 로그인해야 한다.
- 계정별 로그인 5회 연속 실패 시 5분 잠금. 429의 Retry-After를 전달하며 CORS에도 노출한다.
- 재설정 메일은 60초 대기·30분 유효. 재전송 성공 시 이전 링크 무효화. 변경 성공 시 비밀번호·토큰 소모·전체 기기 세션 폐기를 원자 처리한다.
- 새 비밀번호는 PBKDF2로 저장해 다국어 64자 입력을 지원한다. 기존 접두사 없는 BCrypt 해시도 검증한다.
- 실제 서비스 약관·개인정보·14세 이상·마케팅 4개 게시 자료를 DB에서 읽고 가입 시 현재 버전과 필수 동의를 검사한다. 동의 이력은 가입 트랜잭션에 저장한다.
- 탈퇴 후 7일 제한은 정규화 이메일/Google subject의 HMAC 지문을 검사한다. 후속 탈퇴 구현은 같은 탈퇴 트랜잭션에서 RejoinRestrictionService.restrictAfterWithdrawal을 호출해야 한다.

## 필요한 실제 값

| 항목 | 연결 위치 | 현재 상태 |
| --- | --- | --- |
| 실제 약관 4항목·게시 버전 | published_terms | 미제공. 임의 시드 없음 |
| Android HTTPS 앱 링크 | PASSWORD_RESET_LINK_BASE_URL | 필수. 없거나 잘못되면 기동 실패 |
| Google 서버 검증 audience | GOOGLE_CLIENT_ID | 실제 콘솔·Flutter 연동 미검증 |
| SMTP | MAIL_* 및 MAIL_FROM | 실제 메일 수신 미검증 |
| JWT 키 | JWT_SECRET | 운영 환경에 안전하게 주입 |
| 탈퇴 지문 키 | REJOIN_HMAC_SECRET | 운영 필수. 제한 기간 동안 동일 키 유지 |

SMTP 연결·읽기·쓰기 시간 제한 기본값은 각각 5000/10000/10000ms다. MAIL_CONNECTION_TIMEOUT/MAIL_READ_TIMEOUT/MAIL_WRITE_TIMEOUT으로 양의 유한값을 설정한다. prod는 STARTTLS enable/required를 모두 true로 고정한다. dev의 Mailpit 연결만 MAIL_STARTTLS_ENABLE/MAIL_STARTTLS_REQUIRED 기본 false를 허용한다.

published_terms의 terms_id는 SERVICE_TERMS, PRIVACY, AGE_OVER14, MARKETING이다. 앞 3개 required=true, MARKETING=false다. SERVICE_TERMS/PRIVACY는 can_view=true 및 승인된 실제 content, 나머지 2개는 can_view=false/content=null로 게시한다. published_version은 실제 게시 버전이다. 약관이 비어 있으면 조회·가입을 성공으로 처리하지 않는다. 가입 이후 정책 변경/동의 철회는 후속 도메인 범위다.

## DB 준비와 이관

Flyway 자동 실행은 도입하지 않았다. 운영 프로필의 ddl-auto=validate를 유지한다.

- **빈 DB:** [auth-schema-mysql.sql](auth-schema-mysql.sql)을 적용한 후 애플리케이션 validate로 확인한다. 격리 MySQL 8.0.42에서 Hibernate가 만든 실제 스키마를 추출했다. 목표 Compose 버전 8.4에서의 최종 검증은 별도다.
- **기존 f2a545e DB:** 쓰기를 중단하고 백업·복구 테스트를 한 뒤 [1단계](auth-upgrade-phase1.sql)를 적용한다. 기존 member_type/name_key는 임의로 채우지 않는다. 기존 회원을 검토한 매핑으로 채우고 [2단계](auth-upgrade-phase2.sql)를 적용한다. 실제 DB의 인덱스 이름이 다르면 SHOW INDEX로 대조한다.
- 이름 비교 키는 Java Normalizer.Form.NFC 후 Locale.ROOT 소문자화다. 기존 10자 초과/특수문자 닉네임을 자동 절단하지 않는다. 충돌과 기존 회원 유형은 이관 전에 결정한다. 없는 연령대·과거 약관 동의·작가 승인 이력을 만들어 넣지 않는다.
- 기존 google_subject 유일 인덱스의 이름은 생성형일 수 있다. 열과 유일성을 확인하고 uk_members_google_subject로 이름을 맞춰야 경쟁 충돌이 명세의 409로 분류된다.
- name_key는 초기 스키마와 두 이관 단계 모두 utf8mb4/utf8mb4_bin을 사용한다. 기존 Auth v2 배포 DB에는 [리뷰 보완 이관](auth-review-hardening.sql)을 한 번 적용한다. 인증 실패 필드와 이메일별 발송 제한 테이블도 추가한다. 새 DB와 f2a545e 이관에는 이 추가 스크립트를 중복 적용하지 않는다.
- 기존 email_verifications에 새 proof_hash가 없으므로 기존 인증 완료 사용자는 재인증이 필요하다. 기존 비밀번호 해시는 변경하지 않는다.
- 운영 DB에는 이 세션에서 접속하거나 이관을 적용하지 않았다. 변경 전/후 실제 데이터 검증·백업 복구는 운영 전 별도 작업이다.
- 리프레시 사용 이력은 계열 재사용 감지에 필요하므로 활성 계열의 이전 토큰을 임의 삭제하지 않는다. 운영 보존/정리 주기는 추후 정해야 한다.

## 검증

`./gradlew clean build --no-daemon`으로 전체 빌드와 테스트를 실행한다. 기본 통합 테스트는 H2 MySQL 모드다.

실제 MySQL은 **데이터를 지워도 되는 전용 테스트 스키마**만 사용한다. AUTH_TEST_DB_URL, AUTH_TEST_DB_DRIVER=com.mysql.cj.jdbc.Driver, AUTH_TEST_DB_USERNAME, AUTH_TEST_DB_PASSWORD를 설정하면 같은 AuthIntegrationTest가 해당 DB에서 실행된다. 기본 AUTH_TEST_DDL_AUTO=create-drop은 테이블을 생성·삭제하므로 운영 DB를 연결하면 안 된다. validate는 준비된 전용 스키마와의 대응 확인용이다.

로컬 검증: MySQL 8.0.42의 별도 127.0.0.1:13316 인스턴스/전용 스키마에서 전체 clean build 성공. H2와 MySQL에서 동시 가입·이름 충돌·증명 재사용·동시 갱신·재설정·기기 격리·전체 세션 폐기를 검증했다. 실제 Google/SMTP/Flutter, 운영 약관, MySQL 8.4, 원격 CI·배포 결과는 포함하지 않는다.

초기 구현 검증은 테스트 40개, 실패·오류·스킵 0개다. 이관 스크립트는 별도 MySQL 테스트 스키마에 이전 구조와 가상 회원을 만든 뒤 검증했다. 매핑 미완료 시 2단계가 중단되며, 검토한 테스트 매핑을 채운 후 기존 10자 초과 이름·비밀번호와 null 연령대가 그대로 보존되는 것을 확인했다.

이관 완료 스키마에 ddl-auto=validate로 애플리케이션을 연결하고 AuthIntegrationTest 22개도 통과했다. 실제 기존 회원 데이터의 유형·이름 매핑과 운영 이관을 대신한 결과는 아니다.

리뷰 보완 후 전체 테스트는 48개다. 추가 검증: 인증메일 동시 최초 발송·60초/시간당 제한·메일 실패 롤백·인증 실패 누적·증명 무효화, Google 토큰 형식 오류, 입력 예외와 내부 오류 구분, prod STARTTLS 강제·시간 제한, 링크 생성자 검증. MySQL에서 초기 스키마와 보완 이관 SQL의 utf8mb4_bin을 조회했고, 보완 이관 스키마에서도 애플리케이션 validate와 OpenAPI 테스트를 통과했다.

비밀번호 재설정의 미가입404·Google전용409·재요청429·발송실패500 및 check-email의 available 응답은 기존 명세가 의도적으로 구분하므로 유지한다. 계정 존재를 숨기는 통합 응답으로의 변경은 공개 이메일 중복 확인까지 포함한 제품 정책 변경이 필요하다.
