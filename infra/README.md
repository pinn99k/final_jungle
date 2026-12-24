# TCOMUSE 인프라 구축 및 배포 가이드

상태: 초안  
기준: [ADR-0005](../docs/adr/0005-tech-stack-and-repo-layout.md) · [ADR-0008](../docs/adr/0008-session-cookie-auth.md) · [ADR-0009](../docs/adr/0009-infra-deployment-topology.md) · [ADR-0010](../docs/adr/0010-realtime-chat-fanout.md) · [ADR-0011](../docs/adr/0011-load-test-and-observability.md)

## 파일 구성

| 파일 | 용도 |
|---|---|
| `infra/docker-compose.yml` | 로컬 개발용 (PostgreSQL 16 `pg_trgm` + Redis 7 `Egx` + `--profile apps`) |
| `infra/docker-compose.app.yml` | 운영 EC2 `#1` (및 `T20` 확장 `#1-b`)용 — 프론트 Nginx + Spring Boot |
| `infra/docker-compose.ai.yml` | 운영 EC2 `#2` (AI/STT)용 — `ai-engine` (RDS 미접속, 리소스 상한 적용) |
| `infra/nginx/default.conf` | 프론트 Nginx SPA + `/health` 설정 |
| `infra/postgres/init.sql` | 로컬 PostgreSQL `pg_trgm` 확장 초기화 |
| `infra/scripts/deploy-targets.sh` · `infra/scripts/publish-deploy-manifest.sh` | 마지막 배포 정보 이후 변경 감지 및 역할별 Compose·이미지 SHA 게시 |
| `infra/scripts/ssm-deploy.sh` | GitHub Actions에서 실행 중인 EC2에 게시한 배포 정보 적용 및 기동 서비스 등록 |
| `infra/scripts/boot-deploy.sh` · `infra/systemd/tcomuse-boot-deploy@.service` | EC2 기동 시 게시된 Compose·ECR 이미지 SHA를 읽어 자동 적용 |
| `.github/workflows/deploy.yml` | `main` push 시 변경 서비스 ECR 빌드와 배포 정보 게시, 실행 중인 EC2에 즉시 적용 |

---

## AWS 콘솔 구축 순서 (`ap-northeast-2` 서울 리전 · Step 1 `~12/25`)

> **보안 원칙 (Public 레포 · `1/12` AWS 오피스 아워 기준)**
> - EC2에 SSH `22`번 포트를 열지 않고 **AWS SSM Session Manager**로 접속·배포합니다.
> - GitHub Actions는 장기 Access Key 대신 **OIDC Role** 임시 자격 증명을 사용합니다.
> - RDS(`:5432`)와 ElastiCache(`:6379`)는 **프라이빗 서브넷 + 내부 보안그룹**에 격리합니다.

### 0. 사전 준비 (AWS Budgets · 도메인 · ACM)
1. **AWS Budgets**: Billing → Budgets → 비용 예산 생성 (`USD 1,000` 크레딧 기준 **50% · 80%** 이메일 경보 설정).
2. **도메인 확보**: Route 53 등록 또는 외부 도메인 NS/DNS 레코드 제어권 확보.
3. **ACM 인증서 발급 (`ap-northeast-2`)**:
   - AWS Certificate Manager → 퍼블릭 인증서 요청 → 도메인 입력(예: `tcomuse.kr`) → **DNS 검증** → CNAME 레코드 등록 후 상태 `발급됨(Issued)` 확인.

---

### 1. VPC · 서브넷 생성 (NAT Gateway 없음)
VPC 콘솔 → **VPC 생성** → **VPC 등(VPC and more)** 선택:
- 이름 태그: `tcomuse`
- IPv4 CIDR: `10.0.0.0/16`
- 가용 영역(AZ) 수: **2** (`ap-northeast-2a`, `ap-northeast-2c`)
- 퍼블릭 서브넷 수: **2** (ALB · EC2 `#1`·`#2`·`#3`)
- 프라이빗 서브넷 수: **2** (RDS · ElastiCache)
- **NAT 게이트웨이: 없음** *(고정비 절감)*
- VPC 엔드포인트: 없음
- DNS 호스트 이름·DNS 확인 활성화 체크 유지
- 생성 후 **퍼블릭 서브넷 2개** 각각 선택 → 작업 → 서브넷 설정 편집 → **퍼블릭 IPv4 주소 자동 할당 활성화** 체크.

---

### 2. 보안그룹(SG) 5종 생성

EC2 → 보안 그룹에서 `tcomuse-vpc` 안에 아래 5개를 생성합니다. *(아웃바운드는 기본 전체 허용 유지, 인바운드 22번 포트 미개방)*

| 보안그룹 이름 | 적용 대상 | 인바운드 포트 | 소스 (허용 대상) | 비고 |
|---|---|---|---|---|
| `tcomuse-sg-alb` | ALB | `80`, `443` | `0.0.0.0/0` | 외부 진입 유일 창구 |
| `tcomuse-sg-app` | EC2 `#1` (`#1-b`) | `80`, `8080` | `tcomuse-sg-alb` | 프론트·Spring |
| `tcomuse-sg-app` | EC2 `#1` (`#1-b`) | `8080` | `tcomuse-sg-ai` | `ai-engine`의 상품 정보 내부 조회(`/internal/*`) |
| `tcomuse-sg-app` | EC2 `#1` (`#1-b`) | `8081` | *(추후 `tcomuse-sg-monitoring`)* | Actuator 퍼블릭 차단 |
| `tcomuse-sg-ai` | EC2 `#2` | `8000` | `tcomuse-sg-alb`, `tcomuse-sg-app` | STT WSS·헬스체크 |
| `tcomuse-sg-rds` | RDS (PG) | `5432` | **`tcomuse-sg-app`만 허용** | `ai-engine` DB 접속 원천 차단 |
| `tcomuse-sg-redis` | ElastiCache | `6379` | `tcomuse-sg-app`, `tcomuse-sg-ai` | 추후 `#3` 모니터링 SG 추가 |

---

### 3. IAM 설정 (EC2 Instance Profile + GitHub Actions OIDC)

#### 3-1. EC2 역할 2종 생성 (신뢰 대상: AWS 서비스 → `EC2`)
1. **`tcomuse-ec2-app-role`** (`#1`, `#1-b`용)
   - 권한 연결: `AmazonSSMManagedInstanceCore`, `AmazonEC2ContainerRegistryReadOnly`
   - *(추후 AWS IVS 연동 시 IVS 최소 권한 인라인 정책 추가)*
2. **`tcomuse-ec2-ai-role`** (`#2`용)
   - 권한 연결: `AmazonSSMManagedInstanceCore`, `AmazonEC2ContainerRegistryReadOnly`
   - 인라인 정책: 작업 `transcribe:StartStreamTranscriptionWebSocket`, 리소스 `*` (음성 인식)
   - EC2 `#2`의 인스턴스 메타데이터 옵션에서 **응답 홉 제한을 `2`** 로 둡니다. `1`이면 컨테이너가 이 권한을 읽지 못합니다.
   - *(추후 AWS Bedrock 채택 시 해당 최소 권한 인라인 정책 추가)*

#### 3-2. GitHub Actions OIDC 공급자 등록
IAM → 자격 증명 공급자 → 공급자 추가 → **OpenID Connect**:
- 공급자 URL: `https://token.actions.githubusercontent.com`
- 대상(Audience): `sts.amazonaws.com`

#### 3-3. GitHub Actions 배포 역할 생성 (`tcomuse-github-deploy-role`)
`<ACCOUNT_ID>`를 본인 AWS 계정 ID(12자리)로 치환해 적용합니다.

**신뢰 정책 (Trust Policy — `main` 브랜치로 제한):**
```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Effect": "Allow",
      "Principal": {
        "Federated": "arn:aws:iam::<ACCOUNT_ID>:oidc-provider/token.actions.githubusercontent.com"
      },
      "Action": "sts:AssumeRoleWithWebIdentity",
      "Condition": {
        "StringEquals": {
          "token.actions.githubusercontent.com:aud": "sts.amazonaws.com",
          "token.actions.githubusercontent.com:sub": "repo:pinn99k@267234140/final_jungle@1499143478:ref:refs/heads/main"
        }
      }
    }
  ]
}
```

> `sub`에 숫자 ID가 들어가는 이유: 2026-07-15 이후 만든 레포는 GitHub이 [소유자·레포 ID를 붙인 형식](https://docs.github.com/en/actions/reference/security/oidc)으로 토큰을 발급합니다. ID 없는 옛 형식을 쓰면 `AssumeRoleWithWebIdentity`가 거부됩니다. 레포 이름을 바꾸거나 이전하면 이 값도 다시 확인합니다.

**권한 정책 (인라인 정책 `tcomuse-github-deploy-policy`):**
```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Sid": "EcrAuth",
      "Effect": "Allow",
      "Action": ["ecr:GetAuthorizationToken"],
      "Resource": "*"
    },
    {
      "Sid": "EcrPushTcomuseRepos",
      "Effect": "Allow",
      "Action": [
        "ecr:BatchCheckLayerAvailability",
        "ecr:CompleteLayerUpload",
        "ecr:InitiateLayerUpload",
        "ecr:PutImage",
        "ecr:UploadLayerPart",
        "ecr:BatchGetImage",
        "ecr:GetDownloadUrlForLayer"
      ],
      "Resource": [
        "arn:aws:ecr:ap-northeast-2:<ACCOUNT_ID>:repository/tcomuse-frontend",
        "arn:aws:ecr:ap-northeast-2:<ACCOUNT_ID>:repository/tcomuse-backend",
        "arn:aws:ecr:ap-northeast-2:<ACCOUNT_ID>:repository/tcomuse-ai-engine"
      ]
    },
    {
      "Sid": "SsmSendCommandToTcomuseEc2",
      "Effect": "Allow",
      "Action": ["ssm:SendCommand"],
      "Resource": "arn:aws:ec2:ap-northeast-2:<ACCOUNT_ID>:instance/*",
      "Condition": {
        "StringEquals": {
          "ssm:resourceTag/Project": "tcomuse"
        }
      }
    },
    {
      "Sid": "SsmRunShellScriptDocument",
      "Effect": "Allow",
      "Action": ["ssm:SendCommand"],
      "Resource": "arn:aws:ssm:ap-northeast-2::document/AWS-RunShellScript"
    },
    {
      "Sid": "SsmReadCommandStatus",
      "Effect": "Allow",
      "Action": ["ssm:ListCommands", "ssm:ListCommandInvocations"],
      "Resource": "*"
    }
  ]
}
```

**추가 인라인 정책 `tcomuse-github-deploy-manifest`:** 역할별 배포 정보를 SSM Parameter Store에 게시하고 실행 중인 EC2만 찾기 위한 권한입니다. 기존 인스턴스 역할의 `AmazonSSMManagedInstanceCore`로 배포 정보를 읽습니다. 표준 String 파라미터에는 비밀값 없이 Compose 템플릿과 이미지 SHA만 담습니다.

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Effect": "Allow",
      "Action": ["ssm:GetParameters", "ssm:PutParameter"],
      "Resource": [
        "arn:aws:ssm:ap-northeast-2:<ACCOUNT_ID>:parameter/tcomuse/deploy/app",
        "arn:aws:ssm:ap-northeast-2:<ACCOUNT_ID>:parameter/tcomuse/deploy/ai"
      ]
    },
    {
      "Effect": "Allow",
      "Action": ["ec2:DescribeInstances", "ssm:DescribeInstanceInformation"],
      "Resource": "*",
      "Condition": {"StringEquals": {"aws:RequestedRegion": "ap-northeast-2"}}
    }
  ]
}
```

---

### 4. AWS ECR 리포지토리 3개 생성
ECR → 프라이빗 리포지토리 생성 (`ap-northeast-2`):
- `tcomuse-frontend`
- `tcomuse-backend`
- `tcomuse-ai-engine`
- 각 리포지토리 → **수명 주기 정책(Lifecycle Policy)** 추가: 태그 상태 `전체`, 개수 `10`개 초과 시 만료(스토리지 누적 방지).

---

### 5. AWS RDS (PostgreSQL 16) 생성
1. RDS → **서브넷 그룹** 생성: `tcomuse-rds-subnet-group` (`tcomuse-vpc`, 프라이빗 서브넷 2개 선택).
2. RDS → **데이터베이스 생성**:
   - 엔진: **PostgreSQL 16**
   - 템플릿: 개발/테스트
   - DB 식별자: `tcomuse-pg`, 마스터 사용자명: `tcomuse`, 비밀번호는 안전하게 별도 보관
   - 인스턴스 클래스: **`db.t3.medium`**
   - 스토리지: `gp3` 20~50 GiB
   - 연결: `tcomuse-vpc`, 서브넷 그룹 `tcomuse-rds-subnet-group`, **퍼블릭 액세스: 아니요**, SG: **`tcomuse-sg-rds`**
   - 추가 구성 → 초기 데이터베이스 이름: **`tcomuse`**
3. 생성 완료 후 EC2 `#1` 기동 뒤 SSM 세션에서 `pg_trgm` 확장 1회 활성화:
   ```bash
   docker run --rm -e PGPASSWORD='<RDS_PASSWORD>' postgres:16-alpine \
     psql -h '<RDS_ENDPOINT>' -U tcomuse -d tcomuse \
     -c "CREATE EXTENSION IF NOT EXISTS pg_trgm;"
   ```

---

### 6. AWS ElastiCache (Valkey 또는 Redis OSS) 생성
1. ElastiCache → **서브넷 그룹** 생성: `tcomuse-redis-subnet-group` (`tcomuse-vpc`, 프라이빗 서브넷 2개 선택).
2. **파라미터 그룹 생성 (필수 — ADR-0008 세션 종료 시 WebSocket 끊기 이벤트용)**:
   - ElastiCache → 파라미터 그룹 → 생성 (선택한 엔진 패밀리 일치, 예: `valkey8` 또는 `redis7`)
   - 파라미터 편집: **`notify-keyspace-events` = `Egx`** 저장.
3. ElastiCache → **캐시 생성** (자체 캐시 설계 → 클러스터 모드 비활성화):
   - 엔진: **Valkey** *(Redis 7 호환, 비용 약 20% 절감)* 또는 Redis OSS
   - 노드 유형: **`cache.t4g.small`**, 복제본 수: `0` (단일 노드)
   - 네트워크: `tcomuse-vpc`, 서브넷 그룹 `tcomuse-redis-subnet-group`, SG: **`tcomuse-sg-redis`**
   - 파라미터 그룹: 방금 만든 `notify-keyspace-events=Egx` 그룹 선택
   - *(전송 중 암호화 TLS를 켠 경우 EC2 `.env`에 `REDIS_SSL_ENABLED=true`를 설정합니다.)*

---

### 7. EC2 `#1` (`t3.large`) & EC2 `#2` (`t3.medium`) 생성

공통 설정:
- AMI: **Amazon Linux 2023 (64비트 x86)** *(SSM Agent 기본 설치)*
- 키 페어: **키 페어 없이 계속 진행** *(SSM Session Manager 사용)*
- 네트워크: `tcomuse-vpc`, 퍼블릭 서브넷, 퍼블릭 IP 자동 할당 활성화
- 스토리지: `gp3` **30 GiB**
- 고급 세부 정보 → **사용자 데이터(User Data)** 아래 스크립트 붙여넣기:

```bash
#!/usr/bin/env bash
set -euxo pipefail

dnf update -y
dnf install -y docker jq

systemctl enable --now docker

# Docker Compose v2 플러그인 설치 (x86_64)
mkdir -p /usr/local/lib/docker/cli-plugins
COMPOSE_VER="v2.32.4"
curl -fsSL "https://github.com/docker/compose/releases/download/${COMPOSE_VER}/docker-compose-linux-x86_64" \
  -o /usr/local/lib/docker/cli-plugins/docker-compose
chmod +x /usr/local/lib/docker/cli-plugins/docker-compose

mkdir -p /opt/tcomuse
chmod 700 /opt/tcomuse
```

인스턴스별 차이 *(태그 `Project`·`Role`은 SSM 배포 대상 매칭에 사용되므로 정확히 입력)*:

| 항목 | EC2 `#1` (앱) | EC2 `#2` (AI/STT) |
|---|---|---|
| 인스턴스 유형 | **`t3.large`** | **`t3.medium`** |
| 보안그룹 | `tcomuse-sg-app` | `tcomuse-sg-ai` |
| IAM 인스턴스 프로파일 | `tcomuse-ec2-app-role` | `tcomuse-ec2-ai-role` |
| 태그 `Name` | `tcomuse-app-1` | `tcomuse-ai-1` |
| 태그 `Project` | **`tcomuse`** | **`tcomuse`** |
| 태그 `Role` | **`app`** | **`ai`** |

#### EC2 기동 후 `/opt/tcomuse/.env` 작성 (SSM Session Manager 접속)
EC2 콘솔 → 인스턴스 선택 → **연결** → **Session Manager** → 연결 후 `sudo -i`로 작성합니다.

**EC2 `#1` (`/opt/tcomuse/.env`):**
```dotenv
SPRING_PROFILES_ACTIVE=prod
JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=70.0 -XX:+UseG1GC
SPRING_DATASOURCE_URL=jdbc:postgresql://<RDS_ENDPOINT>:5432/tcomuse
SPRING_DATASOURCE_USERNAME=tcomuse
SPRING_DATASOURCE_PASSWORD='<RDS_PASSWORD>'
REDIS_HOST=<ELASTICACHE_PRIMARY_ENDPOINT>
REDIS_PORT=6379
REDIS_PASSWORD=
REDIS_SSL_ENABLED=false
TEST_ACCOUNT_PASSWORD='<시연용 쇼호스트·구매자·기업 비밀번호, 비우면 만들지 않음>'
TEST_ADMIN_PASSWORD='<시연용 운영자 비밀번호, 위와 다른 값, 비우면 만들지 않음>'
AWS_REGION=ap-northeast-2
APP_CORS_ALLOWED_ORIGIN=https://<SERVICE_DOMAIN>
```

**EC2 `#2` (`/opt/tcomuse/.env` — ADR-0005 경계: PostgreSQL 접속 정보 절대 기입 금지):**
```dotenv
REDIS_HOST=<ELASTICACHE_PRIMARY_ENDPOINT>
REDIS_PORT=6379
REDIS_PASSWORD=
REDIS_SSL_ENABLED=false
AWS_REGION=ap-northeast-2
LLM_API_KEY=
STT_API_KEY=
```
비밀번호·키는 작은따옴표로 감쌉니다. 따옴표가 없으면 Docker Compose가 값 안의 `$`를 변수로 바꿔 다른 비밀번호가 됩니다.
작성 후 `chmod 600 /opt/tcomuse/.env` 실행.

---

### 8. ALB · 타깃 그룹 3개 · HTTPS 리스너 · DNS 연결

1. **타깃 그룹 3개 생성** (대상 유형: `인스턴스`, 프로토콜 `HTTP`, `tcomuse-vpc`):

   | 타깃 그룹 이름 | 포트 | 헬스체크 경로 | 등록 대상 |
   |---|---|---|---|
   | `tcomuse-tg-frontend` | `80` | `/health` | EC2 `#1` |
   | `tcomuse-tg-backend` | `8080` | `/api/health` | EC2 `#1` |
   | `tcomuse-tg-ai` | `8000` | `/stt-health` | EC2 `#2` |

2. **ALB 생성** (EC2 → 로드 밸런서 → Application Load Balancer):
   - 이름: `tcomuse-alb`, 체계: 인터넷 경계, 매핑: **퍼블릭 서브넷 2개**, SG: **`tcomuse-sg-alb`**
   - 리스너 `HTTP :80` → `HTTPS :443` 영구 리다이렉트(301)
   - 리스너 `HTTPS :443` → ACM 인증서 연결, 기본 작업: `tcomuse-tg-frontend` 전달
3. **HTTPS `:443` 경로 기반 규칙 추가**:
   - 우선순위 `10`: 경로 패턴 `/api/*`, `/ws`, `/ws/*` 중 하나 → `tcomuse-tg-backend` 전달
   - 우선순위 `20`: 경로 패턴 `/stt-ws*` 또는 `/stt-health` → `tcomuse-tg-ai` 전달
   - 기본 규칙 (`/*`): `tcomuse-tg-frontend` 전달
4. **ALB 속성 편집 (WebSocket 유지)**:
   - `유휴 제한 시간(Idle timeout)` 기본 60초 → **`300`초**로 상향 (`wss://` 연결 유지).
5. **DNS 연결**: Route 53(또는 외부 DNS)에서 도메인 A(Alias) / CNAME을 `tcomuse-alb` DNS 이름으로 연결.

---

### 9. GitHub Actions 등록 및 `12/25` 배포 검증

1. GitHub 저장소 **Settings → Secrets and variables → Actions**:
   - **Secrets** 추가:
     - `AWS_DEPLOY_ROLE_ARN` = `arn:aws:iam::<ACCOUNT_ID>:role/tcomuse-github-deploy-role`
   - **Variables** 추가:
     - `AWS_REGION` = `ap-northeast-2`
     - `SERVICE_DOMAIN` = `<서비스 도메인>` (예: `tcomuse.kr`)
     - `DEPLOY_ENABLED` = `true` *(Step 1~8 준비 완료 후 활성화)*
2. **최초 배포 실행**: GitHub Actions → `deploy` → **Run workflow** (`target: all`) 실행.
   - **상시 배포**: `main` 머지 시 마지막 게시 커밋 이후 바뀐 이미지를 빌드해 ECR에 저장합니다. 해당 역할에 필요한 빌드가 모두 성공하면 이미지 SHA와 Compose 파일을 `/tcomuse/deploy/app` 또는 `/tcomuse/deploy/ai` 표준 String 파라미터에 함께 게시합니다(값 한도 4 KiB). 서버가 켜져 있으면 즉시 SSM 배포하고, 꺼져 있으면 다음 기동까지 대기합니다.
   - **EC2 기동 배포**: 최초 SSM 배포에서 `tcomuse-boot-deploy@app.service` 또는 `tcomuse-boot-deploy@ai.service`를 등록합니다. 이후 기동 시 기존 IAM 역할로 게시된 배포 정보를 읽어 Compose와 정확한 SHA 이미지를 함께 적용합니다. 서버의 `.env`는 유지하며, 헬스체크 성공 시에만 복구 기준을 갱신하고 실패 시 직전 설정으로 복구를 시도합니다. 즉시 배포와 같은 잠금을 사용하며 별도의 GitHub 토큰은 필요하지 않습니다.
   - **EC2 전원 자동화**: 기존 오전 10시 시작·오후 11시 중지 스케줄을 유지하며 배포는 `main` 머지 또는 EC2 기동을 기준으로 실행합니다.
3. **`12/25` 검증 체크리스트**:
   ```bash
   curl -i "https://<SERVICE_DOMAIN>/health"
   curl -i "https://<SERVICE_DOMAIN>/api/health"
   curl -i "https://<SERVICE_DOMAIN>/stt-health"
   ```
   - 3개 타깃 그룹 모두 ALB에서 `healthy` 확인
   - Actuator(`:8081`), RDS(`:5432`), ElastiCache(`:6379`) 외부 접속 차단 확인
   - `frontend/`만 수정한 커밋을 `main`에 머지했을 때 `build-frontend`와 `deploy-app`만 실행되는지 확인
   - 서버가 중지된 동안 머지한 변경이 다음 기동 시 해당 역할의 배포 정보로 적용되는지 확인
