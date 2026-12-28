package dev.devhaul.core

/** 지원 대상 운영체제. OS 별 차이는 이 구분을 기준으로 나눈다. */
enum class OperatingSystem(val label: String) {
    WINDOWS("Windows"),
    MACOS("macOS"),
    LINUX("Linux"),
    ;

    companion object {
        /**
         * [1] 운영체제 판별
         * - 지원하지 않는 이름은 추측하지 않고 null 반환
         */
        fun detect(name: String = System.getProperty("os.name")): OperatingSystem? = when {
            name.startsWith("Windows", ignoreCase = true) -> WINDOWS
            name.startsWith("Mac", ignoreCase = true) -> MACOS
            name.startsWith("Linux", ignoreCase = true) -> LINUX
            else -> null
        }
    }
}
