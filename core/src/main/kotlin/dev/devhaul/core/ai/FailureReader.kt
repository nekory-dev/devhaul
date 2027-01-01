package dev.devhaul.core.ai

enum class ReaderState {
    /** 프로그램이 없거나 켜져 있지 않음 */
    ABSENT,

    /** 프로그램은 있지만 시험해 본 모델이 없음 */
    NO_MODEL,
    READY,
}

/** 실패한 까닭을 사람이 읽기 쉽게 풀어 주는 것. 없어도 모든 기능이 동작해야 한다 */
interface FailureReader {
    fun state(): ReaderState

    /**
     * 빌드 도구가 남긴 말을 한 문장으로 설명함. 틀릴 수 있으므로 원문과 함께 보여 주어야 함
     *
     * @param language 설명을 쓸 언어의 영어 이름
     * @throws java.io.IOException 답을 받지 못함
     */
    fun explain(message: List<String>, language: String): String
}
