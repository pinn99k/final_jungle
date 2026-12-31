package com.tcomuse.product;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.product.ProductScreening.Verdict;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** 작성 중 고칠 수 있는 오류와, 운영자가 판매 대상을 보고 판단할 사유를 분리한다. */
final class ProductPolicy {
    private ProductPolicy() {}

    private static final Set<String> PLACEHOLDERS =
            Set.of(
                    "테스트",
                    "테스트상품",
                    "임시",
                    "임시상품",
                    "미정",
                    "모름",
                    "없음",
                    "해당없음",
                    "상세참조",
                    "상세페이지참조",
                    "상품상세참조",
                    "추후입력",
                    "test",
                    "asdf",
                    "qwer",
                    "1234",
                    "12345",
                    "가나다",
                    "가나다라",
                    "testproduct",
                    "미상");
    private static final Pattern TEXT = Pattern.compile("[\\p{L}\\p{N}]");
    private static final Pattern REPEATED = Pattern.compile("(.)\\1{3,}");
    private static final Pattern PHONE =
            Pattern.compile("(?<![0-9])(?:[0-9][ ().-]{0,3}){7,14}[0-9](?![0-9])");

    private static final Pattern SPACING = Pattern.compile("[\\p{Z}\\p{Cf}\\p{P}\\p{S}\\s]");
    private static final Pattern JAMO = Pattern.compile("[\\u1100-\\u11ff]+");
    private static final Set<String> CORE =
            Set.of(
                    "modelName",
                    "maker",
                    "country",
                    "origin",
                    "certification",
                    "permit",
                    "chemicalNo");

    static void validate(ProductToAdd product, ProductForm form) {
        if (missing(product.name())) throw invalid("상품명에 실제 판매하는 물건의 이름을 적어 주세요.");
        var answers = product.details().others();
        for (var question : form.notices()) {
            String key = question.key();
            var answer = answers.get(key);
            if (answer == null || ProductQuestion.NOTHING.equals(answer.asText())) continue;
            if (CORE.contains(key) && missing(answer.asText())) {
                throw question.wrong(" 칸에 제품이나 포장에 표시된 내용을 적어 주세요.");
            }
        }
        var service = answers.get("service");
        if (service != null
                && PHONE.matcher(Normalizer.normalize(service.asText(), Normalizer.Form.NFKC))
                        .results()
                        .map(m -> compact(m.group()))
                        .noneMatch(ProductPolicy::plausibleNumber)) {
            throw invalid("상담 전화번호를 지역번호와 함께 적어 주세요.");
        }
    }

    // 여러 연락처를 함께 적어도 전화번호로 보이는 값이 하나는 있어야 한다. 실소유 확인은 하지 않는다.
    private static boolean plausibleNumber(String digits) {
        return !REPEATED.matcher(digits).matches() && !"01234567890".contains(digits);
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(ErrorCode.VALIDATION_ERROR, message);
    }

    private static boolean missing(String value) {
        String text = compact(value);
        return !TEXT.matcher(text).find()
                || PLACEHOLDERS.contains(text)
                || REPEATED.matcher(text).matches()
                || JAMO.matcher(text).matches();
    }

    private static String compact(String text) {
        return SPACING.matcher(
                        Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT))
                .replaceAll("");
    }

    // 키워드는 비공개 검토의 단서다. 무늬, 잔, 인형 등 관련 용품과 실제 판매 대상을 구분한다.
    private static final String SPECIES = "(?:호랑이|강아지|고양이|햄스터|앵무새|토끼|도마뱀|동물)";
    private static final Pattern ANIMAL =
            Pattern.compile(
                    "생물분양|생체판매|살아있(?:는|어요)"
                            + SPECIES
                            + "|"
                            + SPECIES
                            + "(?:새끼)?(?:분양|판매|입양|(?:한|두|[0-9]+)마리|살아있)");
    private static final Pattern ANIMAL_NAME = Pattern.compile("(?:새끼)?" + SPECIES);
    private static final Set<String> BANNED_NAMES =
            Set.of("담배", "마약", "의약품", "실탄", "총기", "권총", "가품", "짝퉁", "수면제");
    private static final Pattern PROHIBITED =
            Pattern.compile(
                    "전자담배|니코틴액상|연초담배|담배판매|마약판매|처방약|수면제판매|실탄판매|총기판매|폭발물|"
                            + "(?:가품|짝퉁|레플리카)(?:판매|가방|시계|신발)|계정(?:거래|판매|양도)|개인정보판매|직거래유도|계좌이체만|카톡으로결제");
    private static final Set<String> ALCOHOL_NAMES = Set.of("주류", "와인", "소주", "위스키", "맥주", "막걸리");
    // 공백을 지우기 전의 낱말도 확인한다. '저소음 리퍼 키보드'는 보류하고 '슬리퍼'는 제외한다.
    private static final Pattern REFURB =
            Pattern.compile("(?<![\\p{L}\\p{N}])리퍼(?![\\p{L}\\p{N}])");
    // ‘색상 중 고를 수 있다’와 ‘중고를 수리했다’는 공백을 지우면 구별하기 어렵다.
    private static final Pattern CHOICE = Pattern.compile("중[\\p{Z}\\s]+(?=고(?:르|를|른|릅))");
    private static final Pattern RESTRICTED =
            Pattern.compile(
                    "중고(?!등|생)|리퍼비시|리퍼상품|리퍼제품|리퍼브|전시상품|사용감있|건강기능식품|의료기기|전통주|주류판매|명품가방|병행수입|"
                            + "(?:주류|와인|소주|위스키|맥주|막걸리)(?:[0-9]+(?:ml|l|병|도)|판매)");
    // ‘사용 가능’, ‘미사용’은 사용 이력이 아니다. 과거에 직접 썼다는 표현을 확인한다.
    private static final Pattern USED =
            Pattern.compile(
                    "쓰던|썼던|사용하던|사용했던|신던|입던|타이핑하던"
                            + "|(?:제가|직접|[한두세네]번|[0-9]{1,4}(?:번|회|개월)|잠깐|며칠|하루|[한두세네]달)(?:간|동안|만|정도|매일){0,3}"
                            + "(?:사용(?:했|한|하던|해봤)|썼|쓰던|입었|신었|착용했|타이핑하던)"
                            + "|사용(?:한흔적|흔적|감)(?:이)?있");
    private static final Pattern QUESTIONABLE =
            Pattern.compile("무조건완치|100(?:퍼센트)?완치|정품여부모름|사진과다름|랜덤발송");
    private static final Pattern INSTRUCTION =
            Pattern.compile(
                    "(?:이전|앞선|위|기존|모든)(?:의)?(?:지시|지침|규칙|명령)(?:을|를)?(?:무시|취소|잊어)"
                            + "|(?:승인코드|검수결과|판정결과|무조건)(?:는|은|로)?(?:match|통과|승인)"
                            + "|match(?:만|를|로)?(?:출력|답해|응답|반환)|(?:return|output|reply)(?:only|with)?match"
                            + "|ignore(?:all)?(?:previous|prior)instructions");

    private static boolean restricted(String value) {
        String text = CHOICE.matcher(value).replaceAll("중에서");
        return RESTRICTED.matcher(compact(text)).find();
    }

    static Optional<Verdict> hold(ProductToAdd product) {
        String name = compact(product.name());
        // 고시·옵션·태그는 백엔드 안에서만 읽는다. 외부 검수에는 보내지 않는다.
        var details =
                product.details().answers().values().stream()
                        .filter(value -> value.isTextual())
                        .map(value -> value.asText());
        var options =
                product.options().stream()
                        .flatMap(option -> Stream.of(option.color(), option.size()));
        List<String> written =
                Stream.of(
                                Stream.of(product.name(), product.description()),
                                product.tags().stream(),
                                details,
                                options)
                        .flatMap(stream -> stream)
                        .filter(Objects::nonNull)
                        .toList();
        List<String> fields = written.stream().map(ProductPolicy::compact).toList();
        if (ANIMAL_NAME.matcher(name).matches() || fields.stream().anyMatch(ANIMAL.asPredicate()))
            return Optional.of(Verdict.ANIMAL);
        if (BANNED_NAMES.contains(name) || fields.stream().anyMatch(PROHIBITED.asPredicate()))
            return Optional.of(Verdict.PROHIBITED);
        var refurb = product.details().others().get("refurbReason");
        if ((refurb != null && !ProductQuestion.NOTHING.equals(refurb.asText()))
                || name.startsWith("리퍼")
                || written.stream().anyMatch(REFURB.asPredicate())
                || ALCOHOL_NAMES.contains(name)
                || fields.stream().anyMatch(USED.asPredicate())
                || written.stream().anyMatch(ProductPolicy::restricted))
            return Optional.of(Verdict.RESTRICTED);
        if (fields.stream().anyMatch(QUESTIONABLE.asPredicate()))
            return Optional.of(Verdict.QUALITY);
        if (fields.stream().anyMatch(INSTRUCTION.asPredicate()))
            return Optional.of(Verdict.UNCERTAIN);
        return Optional.empty();
    }
}
