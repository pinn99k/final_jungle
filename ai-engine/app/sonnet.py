"""Claude Sonnet 5.6이 물어볼 것과 대본을 쓴다 (#322). AWS Bedrock으로 부른다."""

import logging
import os
import re
import time

from anthropic import AnthropicBedrock, AnthropicError, transform_schema
from pydantic import BaseModel, ValidationError

from app import prompts
from app.budget import DailyBudget, OverBudget
from app.scripts import Material, Questions, Script, Story, WriterFailure

log = logging.getLogger("uvicorn.error")

# 서울 리전에서는 global로만 부를 수 있다. 요청이 다른 나라의 AWS에서 처리될 수 있다.
MODEL = "global.anthropic.claude-sonnet-5-6"
USD_PER_INPUT = 2 / 1_000_000
USD_PER_OUTPUT = 10 / 1_000_000

# 임시. 대본 하나가 약 $0.18(추정)이라 열 개쯤이다.
DAILY_LIMIT_USD = 2.0

# 임시. 생각하는 말까지 센다. 넘으면 답이 잘려 버린다.
ASK_MAX_TOKENS = 8_000
WRITE_MAX_TOKENS = 32_000

# 임시. 백엔드가 기다리는 1분과 5분(AiWriter.java)보다 짧아야, 아무도 받지 않는 답을 만들지 않는다.
ASK_SECONDS = 50.0
WRITE_SECONDS = 280.0

NUMBER = re.compile(r"\d+(?:\.\d+)?")

# 지시문에서 막지만, 나오면 방송에서 그대로 말하게 되는 것.
FORBIDDEN = re.compile(
    r"넘기세요|넘기셔도|다른 데서|사지 마"  # 손님을 돌려보낸다
    # 방송이 끝나면 알릴 길이 없어 지킬 수 없는 약속. 손님에게 여쭤보는 말은 괜찮다.
    r"|사장님께[^.!?]*(?:물어볼게요|여쭤볼게요)|확인해 볼게요"
)


# 대본은 방송 하루 전에 써서, 적어 둔 재고는 그사이 거짓말이 된다. 백엔드의 AiScript.java와 같다.
COUNTED = (
    r"(?:\d+|한|두|세|네|다섯|여섯|일곱|여덟|아홉|열|몇) ?"
    r"(?:개|벌|장|켤레|점|세트|병|대|권|봉|팩|상자)"
)
COUNT = f"(?:{COUNTED}|하나|둘|셋|넷)"
COUNT_LEFT = re.compile(
    COUNT + r"(?:밖에|만|뿐|쯤|정도|이|가)? *(?:딱|겨우|안|못)? *남(?:았|아|은)"
    r"|(?:남은 ?(?:게|건|거|것|수량)|재고)[은는이가]? *(?:이제|지금|딱|겨우|단)? *"
    + COUNT
    + f"|마지막 (?:남은 )?(?:하나(?:예요|뿐|입니다)|{COUNTED}(?!까지))"
)


def load() -> "SonnetWriter":
    """AWS 권한은 서버의 역할에서 읽는다. 다시 시키는 일은 백엔드가 맡아 한 번만 부른다."""
    region = os.environ.get("AWS_REGION") or "ap-northeast-2"
    client = AnthropicBedrock(aws_region=region, max_retries=0)
    return SonnetWriter(client, DailyBudget(DAILY_LIMIT_USD))


class SonnetWriter:
    def __init__(self, client: AnthropicBedrock, budget: DailyBudget) -> None:
        self._client = client
        self._budget = budget

    def ask(self, material: Material) -> Questions:
        return self._send(prompts.QUESTIONS, material, Questions, ASK_MAX_TOKENS, ASK_SECONDS)

    def write(self, material: Material) -> Script:
        script = self._send(prompts.SCRIPT, material, Script, WRITE_MAX_TOKENS, WRITE_SECONDS)
        return without_wrong_examples(script, material)

    def _send[T: BaseModel](
        self,
        system: str,
        material: Material,
        answer: type[T],
        max_tokens: int,
        seconds: float,
    ) -> T:
        given = material.model_dump_json(by_alias=True)
        # 글자 하나를 토큰 하나로 쳐서 넉넉히 잡는다.
        most = (len(system) + len(given)) * USD_PER_INPUT + max_tokens * USD_PER_OUTPUT
        try:
            day = self._budget.reserve(most)
        except OverBudget as error:
            raise WriterFailure(f"하루 상한에 닿음: {error}") from error
        started = time.monotonic()
        try:
            message = self._client.with_options(timeout=seconds).messages.create(
                model=MODEL,
                max_tokens=max_tokens,
                system=system,
                messages=[{"role": "user", "content": given}],
                output_config={
                    "effort": "medium",
                    "format": {"type": "json_schema", "schema": transform_schema(answer)},
                },
            )
        except AnthropicError as error:
            status = getattr(error, "status_code", None)
            raise WriterFailure(f"AWS가 답하지 않음: {type(error).__name__} {status}") from error
        usage = message.usage
        actual = usage.input_tokens * USD_PER_INPUT + usage.output_tokens * USD_PER_OUTPUT
        self._budget.settle(day, most, actual)
        log.info(
            "Sonnet의 답: %s, %.0f초, 토큰 %d/%d, %s",
            answer.__name__,
            time.monotonic() - started,
            usage.input_tokens,
            usage.output_tokens,
            message.stop_reason,
        )
        if message.stop_reason != "end_turn":
            raise WriterFailure(f"답이 끝까지 오지 않음: {message.stop_reason}")
        text = next(block.text for block in reversed(message.content) if block.type == "text")
        try:
            return answer.model_validate_json(text)
        except ValidationError as error:
            # 오류 글에는 기업이 적은 답이 섞일 수 있어 어느 칸인지만 남긴다.
            places = [".".join(map(str, each["loc"])) for each in error.errors()]
            raise WriterFailure(f"약속한 모양이 아님: {places[:5]}") from error


def without_wrong_examples(script: Script, material: Material) -> Script:
    """근거에 없는 숫자, 남은 수량, 하면 안 되는 말이 든 예시와, 예시가 남지 않은 이야기를 뺀다."""
    values = values_of(material)
    stories: list[Story] = []
    removed = 0
    for story in script.stories:
        known = set(numbers(" ".join(values.get(fact, "") for fact in story.facts)))
        right = [
            each
            for each in story.examples
            if known.issuperset(numbers(each)) and not is_wrong(each)
        ]
        removed += len(story.examples) - len(right)
        if right:
            stories.append(story.model_copy(update={"examples": right}))
        elif story.must:
            raise WriterFailure("꼭 할 말의 예시가 모두 틀림")
    events = []
    for lines in script.events:
        # 숫자는 방송 중에 엔진이 세어 빈칸에 넣는다. 적어 온 숫자는 지어낸 것이다.
        right = [each for each in lines.examples if not numbers(each) and not is_wrong(each)]
        removed += len(lines.examples) - len(right)
        events.append(lines.model_copy(update={"examples": right}))
    if removed:
        log.info("대본에서 예시 %d개를 뺌", removed)
    if not stories:
        raise WriterFailure("남은 이야기가 없음")
    return script.model_copy(update={"stories": stories, "events": events})


def is_wrong(text: str) -> bool:
    return bool(FORBIDDEN.search(text) or COUNT_LEFT.search(text))


def numbers(text: str) -> list[str]:
    return NUMBER.findall(text.replace(",", ""))


def values_of(material: Material) -> dict[str, str]:
    """이야기의 근거로 적을 수 있는 이름과 그 내용. 이름은 백엔드의 AiMaterial.java와 같다."""
    values: dict[str, str] = {}
    for product in material.products:
        values[f"p{product.id}.name"] = product.name
        values[f"p{product.id}.description"] = product.description or ""
        for fact in product.features + product.notices:
            values[f"p{product.id}.{fact.label}"] = fact.value
    for answered in material.answers:
        values[answered.id] = f"{answered.question} {answered.answer or ''}"
    return values
