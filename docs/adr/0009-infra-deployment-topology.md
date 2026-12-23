# 0009. EC2 3대 역할 분리·RDS·ElastiCache·ALB/ACM·paths 기반 CI/CD로 인프라를 구성한다

상태: 확정
날짜: 2026-12-22
결정한 사람: 김우진
관련: [#60 (T19)](https://github.com/pinn99k/final_jungle/issues/60), docs/product/decisions.md (T01, T02, T05, T11, T12, T19, T20, T21), docs/product/plan.md §8.2

## 한 줄 요약
송출(AWS IVS)과 STT(외부 API) 방향 합의로 미디어·GPU 서버를 배제하고, **단일 도메인 + ALB 경로 분기** 뒤에 CPU EC2 3대 역할 분리(`#1 프론트·Spring`, `#2 AI/STT`, `#3 모니터링·k6`) + AWS RDS(PostgreSQL) + AWS ElastiCache(Redis/Valkey) + `paths` 기반 CI/CD로 단계 배포한다.

## 맥락
프론트엔드, Spring 백엔드, Python AI/STT 브릿지, PostgreSQL, Redis, 그리고 부하 생성·관측 스택(`k6`, Prometheus·Grafana)을 4주 안에 안정적으로 배포·증명해야 한다.

특히 브라우저의 `getUserMedia()`와 `AudioWorklet`은 `localhost` 외 환경에서 **HTTPS(`https://`, `wss://`)가 필수**이므로 `12/30` MVP 1차 배포 시점부터 도메인·TLS가 붙어야 한다. 또한 이후 `T20`(Spring 2대 수평 확장)과 `T21`(무오염 부하 측정·AI 장애 격리)을 재구축 없이 검증하려면 앱·데이터·AI·모니터링의 경계를 처음부터 분리해야 한다.

### 제약
- 개발 기간 약 4주(`12/30` MVP 1차, `1/6` 서비스 체험, `1/12` AWS 오피스 아워, `1/13` 폴리싱, `1/23` 최종 발표).
- AWS 크레딧 USD 1,000 (`ap-northeast-2` 서울 리전 기준, EC2·RDS·ElastiCache·ALB·AWS IVS 등 AWS 관리형 리소스 포함. 외부 타사 STT·LLM API는 크레딧 대상이 아니므로 별도 비용 상한 관리, AWS Transcribe·Bedrock 채택 시 크레딧 적용 여부를 사전 확인).
- 선행 방향(각 ADR 제안 진행 중): `T01` AWS IVS(LL-HLS) 채택(MediaMTX 운영 송출 서버 제외), `T02` 브라우저 `AudioWorklet` + PCM/WSS(`/stt-ws`) 분기, `T05` 외부 STT API 채택(자체 GPU EC2 제외).
- `T11` 앱 디렉토리 구조(`frontend/`, `backend/`, `ai-engine/`, `infra/`) 확정 시 CI `paths` 필터와 동기화.

## 판단 기준
1. `12/30` MVP 1차 발표 전 HTTPS(`wss://`) 포함 수직 배포가 가능한가
2. `T20`(Spring 다중화)과 `T21`(무오염 계측·AI 장애 격리)을 재구축 없이 증명할 수 있는가
3. AWS 크레딧 USD 1,000 내 운영 가능하고 `1/12` AWS 오피스 아워 보안 점검을 통과할 수 있는가

## 선택지

### A. 단일 EC2 올인원 + Nginx/Certbot
- 어떻게 동작하나: EC2 1대에 Docker Compose로 앱·AI/STT·PostgreSQL·Redis·모니터링을 모두 띄운다.
- 장점: 초기 구축 시간이 가장 짧고 고정비가 최소다.
- 단점: 부하 테스트 시 k6·모니터링·AI가 Spring·DB와 CPU/메모리를 경합해 계측이 오염된다. AI 서버 강제 중단 시 장애 격리 증명력이 약하고 Spring 수평 확장이 불가능하다.
- 비용·난이도: 낮음 / 낮음.

### B. EC2 2대 분리 (`#1 앱+PG+Redis`, `#2 AI/STT+모니터링`) + Nginx/Certbot
- 어떻게 동작하나: `#1`에 웹·Spring·DB·Redis를, `#2`에 AI/STT와 모니터링을 올리고 Nginx + Certbot으로 TLS를 처리한다.
- 장점: RDS·ALB 비용을 아끼고 관리 인스턴스를 2대로 줄인다.
- 단점: `#1`에서 50만 상품·한정 딜 부하 시 앱과 DB가 리소스를 경합하며, `T20` Spring 2대 확장 시 DB 분리·로드밸런싱 재작업이 필요하다. `#2`에서 k6·모니터링이 AI 지연 계측을 간섭한다.
- 비용·난이도: 낮음 / 중간.

### C. EC2 3대 역할 분리(단계 기동) + AWS RDS(PG) + ElastiCache(Redis) + 단일 도메인 ALB/ACM(`wss://`) + `paths` CI/CD (선택)
- 어떻게 동작하나:
  1. **도메인 배치 (단일 도메인 경로 분기)**: 프론트와 API를 단일 도메인(`https://<domain>`)에 두고 ALB에서 경로로 분기한다(`/*` → `#1` 프론트 Nginx, `/api/*`·`/ws/*` → `#1` Spring, `/stt-ws/*` → `#2` STT 브릿지). Same-Origin 구조로 CORS·서드파티 쿠키(Safari/모바일 QR) 이슈를 제거해 `T12`(세션 쿠키/JWT) 선택 제약을 없앤다(단, `T12` 제안안인 세션 쿠키 채택 시 `T20` Spring 2대 확장을 위해 `Spring Session + Redis` 공유 전제).
  2. **Step 1~2 (`~12/30` MVP)**: ALB + ACM(`https://`, `wss://`) 뒤에 EC2 `#1`(프론트 Nginx + Spring 컨테이너 분리, `t3.large`) + EC2 `#2`(Python `stt-bridge` + `ai-engine` 컨테이너 분리 및 CPU·메모리 상한 적용, `t3.medium`) + **AWS RDS(PostgreSQL, `db.t3.medium`)** + **AWS ElastiCache(Redis 호환 Valkey 또는 Redis OSS, `cache.t4g.small`, 파라미터 그룹 `notify-keyspace-events=Egx`)**를 초기부터 외부 관리형으로 분리 기동한다. 프론트 정적 산출물은 MVP에서 `#1` Nginx로 서빙하고 여유 시 S3+CloudFront로 이전할 수 있다.
  3. **Step 3~4 (`1/6~1/13` 검증)**: EC2 `#3`(Prometheus + Grafana + k6, `t3.medium`)을 분리 기동해 관측·부하 생성의 리소스 경합을 원천 차단한다. `T20` 증명 시 Spring `#1-b`를 ALB 타깃 그룹에 바로 편입한다.
  4. **CI/CD 및 보안·네트워크 비용**: GitHub Actions `paths` 필터(`frontend/**`, `backend/**`, `ai-engine/**`, `infra/**` — `T11` 확정 시 동기화)로 변경된 서비스만 독립 빌드·배포한다. NAT Gateway 고정비를 피하기 위해 EC2는 퍼블릭 서브넷에 두되 보안그룹(SG)으로 ALB 외 외부 직접 접근을 차단하고, RDS와 ElastiCache는 프라이빗 서브넷에 격리한다. RDS(`:5432`)는 `backend`(`#1`) SG에서만 접근을 허용해 `T11` 제안안의 `ai-engine` PostgreSQL 비접속 경계를 강제하며, ElastiCache(`:6379`)는 `#1`·`#2`(검증 시 `#3` 포함) 내부 SG만, Spring Actuator(`:8081`)는 내부 SG만 허용한다.
- 장점: `12/30`부터 안정적인 `wss://`와 Same-Origin 제공, `#2` 내부 컨테이너 분리로 AI 재배포·OOM 시 음성 중계 무영향, 초기부터 ElastiCache를 외부 분리해 `#1` 재배포·부하 영향 및 `T20` 다중화 시 Redis 이전 작업을 제거하고 Spring 1대→2대 스케일아웃 즉시 가능, 부하 측정 무오염 및 노드·컨테이너 단위 AI 장애 격리 증명 가능.
- 단점: 초기 VPC·보안그룹·ALB·RDS·ElastiCache 세팅에 반나절~1일이 더 들고 월 고정비가 증가한다.
- 비용·난이도: 월 약 USD 250 내외 `[추측: 서울 리전 온디맨드 기준 EC2 3대 약 USD 140 + RDS 약 USD 65 + ElastiCache(cache.t4g.small) 약 USD 19~23 + ALB 약 USD 25, #3/#1-b는 비테스트 시 중지해 절감 가능]` / 중간.

### 비교
| 기준 | A. 단일 EC2 | B. 2대 + Docker DB | C. 3대 분리 + RDS·ElastiCache + ALB/ACM |
|---|---|---|---|
| `12/30` HTTPS(`wss://`) 배포 | 가능 | 가능 | 좋음 (ACM 자동 갱신) |
| 다중화(`T20`) · 무오염 계측(`T21`) | 불가 | 재작업·경합 발생 | 최적 (즉시 확장·격리) |
| 보안·AWS 오피스 아워 대응 | 약함 | 보통 | 강함 (내부망·SG 분리) |
| 예상 월 비용 `[추측]` | 약 USD 80 | 약 USD 120 | 약 USD 250 (크레딧 내 여유) |

## 결정
C를 고른다. IVS와 외부 STT API 방향으로 GPU·미디어 서버 부담이 사라진 만큼, 크레딧 여유를 **측정 신뢰도(3대 분리)·수평 확장성(RDS·ElastiCache + ALB)·보안 격리**에 투자하는 것이 4주 내 핵심 증명(`T20`·`T21`)과 `1/12` AWS 오피스 아워에 가장 유리하다.
- A는 부하 계측 오염과 장애 격리·스케일아웃 불가로 탈락한다.
- B는 초기 비용은 적지만 `T20` 다중화 시점에 DB와 프록시를 다시 뜯어고쳐야 해 4주 일정에 재작업 위험이 크다.

## 트레이드오프
- **초기 세팅 시간**: VPC·보안그룹·ALB/ACM·RDS·ElastiCache 구성에 약 반나절~1일이 선행 투자된다.
- **관리형 고정비**: Docker DB·Redis·Nginx 대비 월 약 USD 110 `[추측]` 추가 비용이 발생한다.
- **ElastiCache 파라미터·접근 제약**: 프라이빗 서브넷 격리로 인해 로컬에서 직접 접속할 수 없으며(점검 시 EC2/SSM 경유 필요), [ADR-0008](0008-session-cookie-auth.md)의 세션 종료 → WebSocket 끊기 이벤트를 위해 파라미터 그룹(`notify-keyspace-events=Egx`)을 반드시 설정해야 한다.
- **ElastiCache의 `CONFIG` 명령 차단**: Spring Session은 이벤트를 쓸 때 기본으로 Redis 설정을 직접 바꾸려 하는데 [ElastiCache는 `CONFIG` 명령을 막는다](https://docs.aws.amazon.com/AmazonElastiCache/latest/dg/ClientConfig.RestrictedCommands.html). 로컬 Docker에서는 되고 배포에서만 앱 시작이 실패할 수 있으므로, `backend`에 `ConfigureRedisAction.NO_OP` 빈을 등록해 자동 설정을 끄고 `12/25` 배포 확인 때 함께 점검한다.

## 검증
- `12/25`까지 `Hello World` 기준 ALB `https://`·`wss://` 헬스체크 및 GitHub Actions `paths` 자동 배포 동작을 확인한다.
- `12/30` MVP 배포 환경에서 실제 도메인으로 `AudioWorklet` → `#2` WSS 음성 전송 및 1채널 방송·구매·경고를 시연한다.
- `1/12` AWS 오피스 아워 전 보안그룹(RDS·ElastiCache·Actuator `:8081` 퍼블릭 차단)과 AWS Budgets 비용 경보(50%·80%)를 점검한다.

## 다시 볼 조건
- `T08` 경량 분류기 추론 시 `#2`(`t3.medium`, 4GB RAM)에서 OOM이나 리소스 경합이 실측되면 `#2` 스케일업(`t3.large`/`c6i.xlarge`)을 우선 적용하고, 필요 시 분리된 `stt-bridge` 컨테이너만 별도 경량 EC2로 이전한다.
- `1/6~1/13` 본격 부하 테스트 중 `t3` 계열 CPU 크레딧 소진으로 지연이 왜곡되면 측정 구간 동안 `#1`·`#2`·`#3`을 고정 성능 인스턴스(`c6i`/`m6i`)로 일시 전환한다. 같은 버스트 계열인 ElastiCache `cache.t4g.small`도 CPU 크레딧을 함께 관측하고, 소진되면 고정 성능 노드(`m` 계열)로 일시 전환한다.
- AWS 누적 비용이 프로젝트 중반에 크레딧의 60%를 넘으면 RDS 스펙 하향(`db.t3.small`)·ElastiCache 스펙 조정(`cache.t4g.micro`) 및 비테스트 시간 `#3`·`#1-b` 중지를 적용한다.
- `T10` 협의 결과 `#2` 다운 시에도 1단계 규칙 보호를 유지하기 위해 규칙 엔진을 `#1`(Spring)에 이중화하기로 하면 배포 구성에 반영한다.

## 참고
- [이슈 #60 (T19)](https://github.com/pinn99k/final_jungle/issues/60)
- [docs/product/decisions.md](../product/decisions.md) (`T01`, `T02`, `T05`, `T11`, `T12`, `T19`)
- [docs/product/plan.md](../product/plan.md) §8.2 마일스톤
