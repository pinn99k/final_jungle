# infra

로컬 Docker와 AWS(서울 리전) 배포 설정. 서버 그림과 포트는 [architecture.md](../docs/architecture.md) 5장에 있다. 공통 규칙은 [루트 AGENTS.md](../AGENTS.md)에 있다.

- 로컬: `docker compose -f infra/docker-compose.yml up -d` (DB와 Redis), 앱까지 켜려면 `docker compose --env-file .env -f infra/docker-compose.yml --profile apps up --build -d`. `--env-file`이 없으면 루트의 `.env`를 읽지 않는다. 배포에서 로드밸런서가 하는 주소 나누기는 로컬에서 `nginx/local.conf`가 한다
- 검사: `docker compose -f infra/docker-compose.yml config -q` (`app`, `ai` 파일도 같게), `bash -n infra/scripts/*.sh`
- AWS를 처음부터 다시 만들 때는 [예전 구축 가이드](https://github.com/pinn99k/final_jungle/blob/f9df895f4f13c752523e53b6b5bc769eac3432a1/infra/README.md)를 본다.

## 지킬 것
- `main`에 머지하면 바로 배포된다. compose와 스크립트를 고친 PR은 인프라 담당자가 확인한다.
- 서버의 비밀값은 EC2의 `/opt/tcomuse/.env`에만 둔다. 값은 작은따옴표로 감싼다. 따옴표가 없으면 Compose가 `$`를 변수로 읽어 다른 값이 된다.
- SSH 22번 포트를 열지 않고 SSM으로 접속한다. RDS 5432, Redis 6379, 백엔드 상태 확인 8081을 외부에 열지 않는다.
- ai-engine 설정에 PostgreSQL 접속 정보를 넣지 않는다.
- 배포가 찾는 값을 바꾸지 않는다: 헬스체크 주소 `/health`, `/api/health`, `/stt-health`, EC2 태그 `Project=tcomuse`와 `Role=app|ai`.
- 배포 정보는 4 KiB까지만 저장된다. 운영 compose 파일에 긴 주석을 넣지 않는다.
- 레포의 이름이나 주인을 바꾸면 AWS 배포 역할의 신뢰 정책도 고쳐야 배포된다.
