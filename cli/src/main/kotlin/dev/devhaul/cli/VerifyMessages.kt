package dev.devhaul.cli

import dev.devhaul.core.verify.BuildTool
import dev.devhaul.core.verify.Cause
import dev.devhaul.core.verify.CauseKind
import dev.devhaul.core.verify.Step
import dev.devhaul.core.verify.StepState

/** 옮긴 프로젝트가 돌아가는지 확인하는 문장. */
interface VerifyMessages {
    val help: String
    val folderHelp: String
    val yesHelp: String
    val startHelp: String
    val nothing: String
    val skipped: String
    val willRun: String
    val confirm: String
    val confirmStart: String
    val confirmNeeded: String
    val cancelled: String
    val noApp: String
    val runYourself: String
    val unknownCause: String
    fun running(step: Step): String
    fun step(step: Step): String
    fun label(state: StepState): String
    fun cause(cause: Cause): String
    fun summary(passed: Int, total: Int): String

    /** 빌드 도구나 앱이 남긴 말의 제목 */
    fun said(step: Step, tool: BuildTool): String

    /** 로컬 AI. [language] 는 AI 에게 알려 줄 언어의 영어 이름 */
    val language: String
    val confirmAi: String
    val aiReading: String
    val aiSaid: String
    val aiStopped: String
    fun aiModelMissing(model: String): String
}

object EnglishVerify : VerifyMessages {
    override val help = "Build and test your projects, and start Spring Boot apps, to see whether they work on this computer. Asks first."
    override val folderHelp = "Project, or folder of projects (default: current folder)"
    override val yesHelp = "Build and test without asking. Does not start apps unless you add --start"
    override val startHelp = "Also start Spring Boot apps without asking. They connect to the databases in their settings"
    override val nothing = "Nothing to verify. Only projects with a Gradle or Maven wrapper (gradlew, mvnw) can be verified."
    override val skipped = "Not verified, no Gradle or Maven wrapper"
    override val willRun = "This runs code from your projects, and may download libraries:"
    override val confirm = "Build and test? [y/N] "
    override val confirmStart =
        "Start Spring Boot apps too? They connect to the databases in their settings and may change them. They are stopped again. [y/N] "
    override val confirmNeeded = "Verifying needs your confirmation. Run it in a terminal, or add --yes."
    override val cancelled = "Nothing was run."
    override val noApp = "No Spring Boot app to start."
    override val runYourself = "To see the full output, run this in the project folder:"
    override val unknownCause = "No known cause found."

    override fun running(step: Step) = when (step) {
        Step.BUILD -> "building..."
        Step.TEST -> "testing..."
        Step.START -> "starting the app..."
    }

    override fun step(step: Step) = when (step) {
        Step.BUILD -> "build"
        Step.TEST -> "tests"
        Step.START -> "app start"
    }

    override fun label(state: StepState) = when (state) {
        StepState.PASSED -> "OK"
        StepState.FAILED -> "FAILED"
        StepState.TIMED_OUT -> "TOO SLOW"
        StepState.SKIPPED -> "SKIPPED"
    }

    override fun cause(cause: Cause) = when (cause.kind) {
        CauseKind.JDK -> "The JDK it needs may be missing. Run devhaul tools"
        CauseKind.COMPILE -> "The code does not compile: ${cause.names.joinToString(transform = ::printable)}. " +
            "The move did not change your code. Check whether it builds on the old computer"
        CauseKind.SETTING -> "Settings without a value: ${cause.names.joinToString(transform = ::printable)}. Check .env or environment variables"
        CauseKind.PROGRAM -> "The build could not start: ${cause.names.joinToString(transform = ::printable)}. Check that it is installed"
        CauseKind.WRAPPER -> "The wrapper's own file is missing (gradle/wrapper or .mvn/wrapper). Copy it from the old computer"
        CauseKind.DATABASE -> "It could not use its database. Check that the database runs and has the data and account it needs"
        CauseKind.DOCKER -> "Docker is needed but not running"
        CauseKind.PORT -> "A port it needs is already in use"
        CauseKind.NETWORK -> "Libraries could not be downloaded. Check the network"
        CauseKind.ENV_FILE -> "There is an example .env file but no .env"
    }

    override fun summary(passed: Int, total: Int) = "$passed of $total projects work here."

    override fun said(step: Step, tool: BuildTool) = when {
        step == Step.START -> "The app said:"
        tool == BuildTool.GRADLE -> "Gradle said:"
        else -> "Maven said:"
    }

    override val language = "English"
    override val confirmAi =
        "A local AI is running. Let it explain errors if something fails? It reads only the error, and nothing leaves this computer. [y/N] "
    override val aiReading = "The local AI is reading the error..."
    override val aiSaid = "The local AI says (may be wrong):"
    override val aiStopped = "The local AI did not answer."
    override fun aiModelMissing(model: String) =
        "Ollama is running, but the model that devhaul was tested with is missing. To let it explain errors, run: ollama pull $model (2.7 GB)"
}

object KoreanVerify : VerifyMessages {
    override val help = "프로젝트를 빌드하고 시험하고 Spring Boot 앱을 켜서, 이 컴퓨터에서 돌아가는지 확인한다. 먼저 묻는다."
    override val folderHelp = "프로젝트 또는 프로젝트들이 있는 폴더 (기본값: 현재 폴더)"
    override val yesHelp = "묻지 않고 빌드하고 시험한다. --start 를 붙이지 않으면 앱은 켜지 않는다"
    override val startHelp = "묻지 않고 Spring Boot 앱도 켠다. 설정에 적힌 DB 에 연결한다"
    override val nothing = "확인할 것이 없다. Gradle 이나 Maven 래퍼(gradlew, mvnw)가 있는 프로젝트만 확인할 수 있다."
    override val skipped = "확인하지 않음. Gradle 이나 Maven 래퍼가 없음"
    override val willRun = "프로젝트의 코드를 실행하고, 라이브러리를 내려받을 수 있다:"
    override val confirm = "빌드하고 시험할까? [y/N] "
    override val confirmStart = "Spring Boot 앱도 켜 볼까? 설정에 적힌 DB 에 연결하고 내용을 바꿀 수 있다. 확인한 뒤 끈다. [y/N] "
    override val confirmNeeded = "실행하려면 확인이 필요하다. 터미널에서 실행하거나 --yes 를 붙인다."
    override val cancelled = "아무것도 실행하지 않았다."
    override val noApp = "켜 볼 Spring Boot 앱이 없다."
    override val runYourself = "전체 출력을 보려면 프로젝트 폴더에서 실행한다:"
    override val unknownCause = "아는 원인을 찾지 못했다."

    override fun running(step: Step) = when (step) {
        Step.BUILD -> "빌드 중..."
        Step.TEST -> "시험 중..."
        Step.START -> "앱을 켜는 중..."
    }

    override fun step(step: Step) = when (step) {
        Step.BUILD -> "빌드"
        Step.TEST -> "시험"
        Step.START -> "앱 기동"
    }

    override fun label(state: StepState) = when (state) {
        StepState.PASSED -> "성공"
        StepState.FAILED -> "실패"
        StepState.TIMED_OUT -> "시간 초과"
        StepState.SKIPPED -> "건너뜀"
    }

    override fun cause(cause: Cause) = when (cause.kind) {
        CauseKind.JDK -> "필요한 JDK 가 없는 것으로 보인다. devhaul tools 로 확인한다"
        CauseKind.COMPILE -> "컴파일되지 않는 코드가 있다: ${cause.names.joinToString(transform = ::printable)}. " +
            "옮기면서 코드를 바꾸지는 않았다. 옛 컴퓨터에서도 빌드되는지 확인한다"
        CauseKind.SETTING -> "값이 없는 설정: ${cause.names.joinToString(transform = ::printable)}. .env 나 환경 변수를 확인한다"
        CauseKind.PROGRAM -> "빌드에 필요한 프로그램을 실행하지 못했다: ${cause.names.joinToString(transform = ::printable)}. 설치되어 있는지 확인한다"
        CauseKind.WRAPPER -> "래퍼의 파일이 없다 (gradle/wrapper 또는 .mvn/wrapper). 옛 컴퓨터에서 가져온다"
        CauseKind.DATABASE -> "DB 를 쓰지 못했다. DB 가 켜져 있고 필요한 데이터와 계정이 있는지 확인한다"
        CauseKind.DOCKER -> "Docker 가 필요한데 켜져 있지 않다"
        CauseKind.PORT -> "필요한 포트를 다른 프로그램이 쓰고 있다"
        CauseKind.NETWORK -> "라이브러리를 내려받지 못했다. 네트워크를 확인한다"
        CauseKind.ENV_FILE -> ".env 의 본보기 파일은 있는데 .env 가 없다"
    }

    override fun summary(passed: Int, total: Int) = "프로젝트 ${total}개 중 ${passed}개가 여기서 돌아간다."

    override fun said(step: Step, tool: BuildTool) = when {
        step == Step.START -> "앱이 남긴 말:"
        tool == BuildTool.GRADLE -> "Gradle 이 남긴 말:"
        else -> "Maven 이 남긴 말:"
    }

    override val language = "Korean"
    override val confirmAi =
        "로컬 AI 가 켜져 있다. 실패하면 오류를 설명하게 할까? 오류만 읽고, 이 컴퓨터 밖으로 나가지 않는다. [y/N] "
    override val aiReading = "로컬 AI 가 오류를 읽는 중..."
    override val aiSaid = "로컬 AI 의 설명 (틀릴 수 있음):"
    override val aiStopped = "로컬 AI 가 답하지 않았다."
    override fun aiModelMissing(model: String) =
        "Ollama 가 켜져 있지만 devhaul 이 시험해 본 모델이 없다. 오류를 설명하게 하려면 실행한다: ollama pull $model (2.7 GB)"
}
