package dev.devhaul.core.pack

import dev.devhaul.core.OperatingSystem
import java.nio.file.Path
import java.text.Normalizer
import kotlin.io.path.pathString

internal fun composed(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFC)

/**
 * macOS 의 이름을 합친 글자(NFC)로 바꿈
 * - macOS 의 디스크에는 한글이 자모로 풀린 이름(NFD)이 있을 수 있는데, Git 과 다른 운영체제는 합친 이름을 씀
 * - 다른 운영체제에서는 두 이름이 서로 다른 파일이므로 그대로 둠
 */
internal fun composed(path: Path, system: OperatingSystem?): Path =
    if (system == OperatingSystem.MACOS) Path.of(composed(path.pathString)) else path
