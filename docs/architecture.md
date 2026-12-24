# 아키텍처 구성도
상태: 초안

서버가 어떻게 놓여 있고, 한 장면에서 데이터가 어디를 지나가는지 그린 문서다. 왜 그렇게 정했는지는 [adr.md](adr.md)에 있다.

## 목차
1. 전체 그림
2. 앱이 맡는 일과 넘지 않는 선
3. 장면마다 데이터가 지나가는 길
4. 고장 났을 때
5. 서버와 배포

## 1. 전체 그림

지금은 켜지기만 하는 앱 세 개와 저장소 두 개가 있다. 점선은 길만 열려 있고 아직 쓰지 않는 연결이다.

```mermaid
flowchart LR
  user["브라우저"] -->|HTTPS| alb["로드밸런서 (ALB)"]
  alb -->|"그 밖의 주소"| front["frontend<br/>화면"]
  alb -->|"/api/*, /ws, /ws/*"| back["backend<br/>업무 규칙"]
  alb -->|"/stt-ws*, /stt-health"| ai["ai-engine<br/>AI 처리"]
  back --> pg[("PostgreSQL")]
  back -.-> redis[("Valkey")]
  ai -.-> redis
```

로드밸런서는 들어온 요청을 주소를 보고 알맞은 앱으로 나눠 보내는 서버다. PostgreSQL은 회원, 주문처럼 오래 남길 데이터를 두는 DB이고, Valkey는 잠깐 쓰는 데이터를 빠르게 주고받는 저장소다. 로컬에서는 같은 용도로 Redis를 쓴다.

## 2. 앱이 맡는 일과 넘지 않는 선

| 앱 | 맡는 일 | 하지 않는 일 |
|---|---|---|
| `frontend/` | 화면을 그리고 서버에 묻는다 | 권한을 정하지 않는다. 화면에서 막는 것은 안내일 뿐이다 |
| `backend/` | 업무 규칙, 권한, 데이터 저장 | AI 처리를 직접 하지 않는다 |
| `ai-engine/` | 음성과 글을 AI로 처리한다 | PostgreSQL에 직접 접속하지 않는다 |

## 3. 장면마다 데이터가 지나가는 길

[요구사항](requirements.md)의 전체 시나리오가 정해지면 장면 하나에 한 절씩 적는다. 누가 무엇을 하면, 어디를 지나, 무엇이 바뀌고, 화면에 무엇이 보이는지 순서대로 쓴다. 갈림길에는 결정 번호(`#99`)를 붙인다.

## 4. 고장 났을 때

멈출 수 있는 것마다 사용자가 무엇을 보게 되는지 정한다. 아직 정하지 않았다.

| 멈춘 것 | 사용자가 보는 것 | 다시 살아나는 방법 | 결정 |
|---|---|---|---|
| ai-engine | | | |
| Valkey (로컬 Redis) | | | |
| backend | | | |
| PostgreSQL | | | |

## 5. 서버와 배포

AWS 서울 리전에 있다. 비밀번호와 키는 레포에 없고 각 서버의 `/opt/tcomuse/.env`에만 있다.

| 서버 | 크기 | 올라간 것 (포트) | 들어올 수 있는 곳 |
|---|---|---|---|
| EC2 1번 `tcomuse-app-1` | t3.large | frontend(80), backend(8080, 상태 확인 8081) | 80은 로드밸런서, 8080은 로드밸런서와 EC2 2번. 8081은 서버 내부에서만 사용한다 |
| EC2 2번 `tcomuse-ai-1` | t3.medium | ai-engine(8000) | 로드밸런서와 EC2 1번 |
| RDS `tcomuse-pg` | db.t3.medium | PostgreSQL 16 (5432) | EC2 1번 |
| ElastiCache | cache.t4g.small | Valkey 8.2.0 (6379) | EC2 1번과 2번 |

EC2와 RDS는 매일 한국 시간 오전 10시에 시작하고 오후 11시에 중지한다.

1. `DEPLOY_ENABLED=true`일 때 `main`이 바뀌면 [GitHub Actions](../.github/workflows/deploy.yml)가 배포를 시작한다. 변경된 앱의 이미지를 만들어 AWS 이미지 저장소(ECR)에 올린다.
2. 앱 서버와 AI 서버별로 이미지 버전과 Compose 설정을 AWS Systems Manager(SSM)에 저장한다.
3. [배포 스크립트](../infra/scripts/ssm-deploy.sh)는 실행 중인 EC2에 바로 적용한다. 꺼진 서버는 다음 부팅 때 등록된 서비스가 SSM에서 최신 설정을 가져와 적용한다.
4. [서버 안에서](../infra/scripts/boot-deploy.sh) Docker Compose가 컨테이너 상태를 최대 180초간 확인한다. 이 단계가 실패하면 이전 설정과 이미지가 남아 있을 때 복구를 시도한다.
5. 배포 작업이 실패하거나 취소되지 않았고 `SERVICE_DOMAIN`이 설정돼 있으면, GitHub Actions가 이번에 바로 적용한 서버만 외부 HTTPS로 확인한다. 앱 서버는 `/health`와 `/api/health`, AI 서버는 `/stt-health`를 호출한다. 부팅 때 적용한 서버는 이 검사를 건너뛴다. 외부 검사 실패 시 자동으로 되돌리지 않는다.
