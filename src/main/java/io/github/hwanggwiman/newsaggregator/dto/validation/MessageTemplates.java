package io.github.hwanggwiman.newsaggregator.dto.validation;

/** 검증 메시지 템플릿 도우미. */
final class MessageTemplates {

    private MessageTemplates() {
    }

    /**
     * 사용자 입력이 섞인 문장을 템플릿 해석 없이 글자 그대로 쓰게 한다.
     *
     * <p>buildConstraintViolationWithTemplate의 인자는 문장이 아니라 템플릿이라 {@code {키}}는 메시지 번들에서 찾아
     * 바꾸고 {@code ${식}}은 식으로 해석한다(설정에 따라). 입력한 라벨이 그대로 들어가므로 이 글자들을 이스케이프한다.
     */
    static String literal(String message) {
        return message.replace("\\", "\\\\")
                .replace("{", "\\{")
                .replace("}", "\\}")
                .replace("$", "\\$");
    }
}
