# ai-engine

Python 3.12, FastAPI. AI 처리를 맡는다. 공통 규칙은 [루트 AGENTS.md](../AGENTS.md)에 있다.

- 처음 한 번 `pip install -r requirements.txt`, 실행은 `python -m app.main`, 확인은 http://localhost:8000/stt-health
- 고친 뒤: `ruff format . && ruff check --fix .`, 검사는 `ruff format --check . && ruff check . && python -m unittest discover -s tests`
- 패키지 버전은 `requirements.txt`에서만 고친다.

## 코드
- PostgreSQL에 직접 접속하지 않는다. CI가 배포 설정을 검사한다.
- 함수의 입력과 출력에 타입을 적는다.
- 돈이 나가는 호출(LLM, 음성 인식)에는 하루 금액 상한과 가짜 모드를 함께 만든다. 테스트에서 진짜로 부르지 않는다.
- 사람이 한 말, 채팅 원문, 키를 로그에 남기지 않는다. 번호, 시각, 길이만 남긴다.
- AI의 답은 형식을 검사한 뒤에 쓴다. 틀리면 버리고 로그를 남긴다.
- `/stt-health`를 바꾸지 않는다. 로드밸런서와 배포가 쓴다.
