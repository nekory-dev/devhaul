package dev.devhaul.core.transfer

import java.security.SecureRandom

/** 11비트씩 6개, 66비트. 묶음을 가로채도 추측마다 scrypt 를 계산해야 해서 대입으로 풀 수 없다 */
private const val WORDS = 6

private val words: List<String> by lazy {
    checkNotNull(object {}.javaClass.getResourceAsStream("/dev/devhaul/core/transfer/words.txt")).bufferedReader().readLines()
}

/** [1] 묶음의 비밀번호로 쓰는 일회용 코드. 네트워크로 보내지 않음 */
fun newTransferCode(random: SecureRandom = SecureRandom()): String = List(WORDS) { words[random.nextInt(words.size)] }.joinToString("-")

/** 사람이 입력한 코드. */
sealed interface TypedCode {
    data class Valid(val code: String) : TypedCode

    /** @property words 목록에 없는 단어. 비어 있으면 단어 수가 다름 */
    data class Invalid(val words: List<String>) : TypedCode
}

/**
 * [2] 입력한 코드 읽기
 * - 대소문자와 구분 기호는 달라도 됨. 잘못 적은 단어는 접속하기 전에 알아냄
 */
fun parseTransferCode(typed: String): TypedCode {
    val parts = typed.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
    val unknown = parts.filter { it !in words }
    return if (unknown.isEmpty() && parts.size == WORDS) TypedCode.Valid(parts.joinToString("-")) else TypedCode.Invalid(unknown)
}
