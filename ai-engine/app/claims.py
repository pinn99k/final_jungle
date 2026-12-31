"""대본을 쓰는 모델과 상관없이, 진행자가 하면 안 되는 말을 대본에서 뺀다 (#322)."""

import logging
import re

from app.scripts import Material, Script, Story, WriterFailure

log = logging.getLogger("uvicorn.error")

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
