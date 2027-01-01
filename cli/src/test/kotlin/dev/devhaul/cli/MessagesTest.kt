package dev.devhaul.cli

import com.github.ajalt.clikt.testing.test
import dev.devhaul.core.OperatingSystem
import dev.devhaul.core.check.CheckProgress
import dev.devhaul.core.check.FailureReason
import dev.devhaul.core.check.FindingKind
import dev.devhaul.core.check.Problem
import dev.devhaul.core.check.Severity
import dev.devhaul.core.git.UncommittedChanges
import dev.devhaul.core.git.UnpushedCommits
import dev.devhaul.core.pack.Amount
import dev.devhaul.core.pack.Mark
import dev.devhaul.core.pack.NoteKind
import dev.devhaul.core.pack.RestoreProblemKind
import dev.devhaul.core.pack.Whereabouts
import dev.devhaul.core.tools.InstallProblemKind
import dev.devhaul.core.tools.Tool
import dev.devhaul.core.tools.ToolState
import dev.devhaul.core.tools.VersionNeed
import dev.devhaul.core.verify.BuildTool
import dev.devhaul.core.verify.Cause
import dev.devhaul.core.verify.CauseKind
import dev.devhaul.core.verify.Step
import dev.devhaul.core.verify.StepState
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MessagesTest {
    private val hangul = Regex("[가-힣ㄱ-ㅎ]")

    private val problems = listOf(
        Problem.ProjectWithoutGit,
        Problem.NoRemote(1),
        Problem.Unpushed(UnpushedCommits(2, listOf("main"), detachedHead = true)),
        Problem.Uncommitted(UncommittedChanges(1, 2)),
        Problem.Stash(2),
        Problem.FolderRemote,
        Problem.SecretSetting,
        Problem.SecretKey,
        Problem.Keystore,
        Problem.IgnoredFiles(listOf("a", "b/")),
        Problem.IgnoredFiles(List(7) { "f$it" }),
        Problem.LocalDatabase("MySQL", running = true, volumes = listOf("a"), unnamedVolumes = 1),
        Problem.LocalDatabase("MySQL", running = false, usesFolder = true),
        Problem.LocalDatabase("MySQL", running = false),
        Problem.DockerVolume(listOf("web")),
        Problem.DockerVolume(emptyList()),
        Problem.UnnamedVolumes(1),
    ) + FailureReason.entries.map { Problem.CheckFailed(it, "detail") }

    private fun everything(messages: Messages) = with(messages) {
        listOf(appHelp, installed, checkHelp, folderHelp, jsonHelp, redactHelp, unsupportedSystem, localeWarning, nothingFound, noLosses(1), losses, checked(1), failures(1), dockerNotFound, moreCautions(1), more(1), skipped("a"), nextStep, detailsKey, finishKey, seeAgain, projectCount(1)) + CheckGroup.entries.map { group(it) + groupHelp(it) } +
            listOf(commandWithDashes("a"), allHelp, checkingDocker, progress(CheckProgress(1)), progress(CheckProgress(2, 1))) +
            limits + Severity.entries.map(::label) + FindingKind.entries.mapNotNull(::advice) +
            // `running` 처럼 이름만 있는 내용은 언어를 가릴 수 없어 제목과 함께 본다
            problems.map { title(it) + detail(it) }
    }

    private fun everything(messages: PackMessages) = with(messages) {
        listOf(help, folderHelp, toHelp, withSecretsHelp, secretHelp, yesHelp, nothingToPack, summary(1, 2, "1 B"), outside, projects, extras, notProject) +
            listOf(secrets, stayingTitle, failedTitle, keyOnly, secretHint, limits, more(1), preview, unknownSecret("a"), confirmSecrets(1)) +
            listOf(pickTitle, pickKeys(null), pickEndKeys, pickSecret, pickKey, pickNothing, pickCount(1, 2, 1, 2, 1, "1 B")) +
            listOf(checkingProjects, amountTitle, amountSize(1, "1 B"), taking(1), leaving(1), turnKeys(null), lossCount(1), reasonsKey, reasonsTitle, backKey, scrollKeys(null), linesOfCode(1), daysWorked(1), almostNoCode, hasReadme, hasDeployment, hasSettings, secretsLater(1), moveKeys(null), lastCommit("a"), lastChange("a"), neverWorked, approveLoss(1), approveLeaving(1)) +
            Mark.entries.map(::mark) + Amount.entries.flatMap { listOf(amount(it), amountHelp(it, 30)) } + Whereabouts.entries.flatMap { listOf(place(it), leftBehind(it)) } +
            listOf(confirmNeeded, cancelled, previewHelp, askFolder, noFolder, password(1), passwordAgain, tryAgain, nothingWritten, passwordMismatch, passwordTooShort(1), passwordUnreadable) +
            listOf(packing("a"), verifying, done("a", 1, "1 B"), keepPassword, changed("a"), destinationInside("a"), failed("a"), verifyFailed) +
            NoteKind.entries.map(::note) + NoteKind.entries.map(::reason)
    }

    private fun everything(messages: UnpackMessages) = with(messages) {
        listOf(projects, extras, help, bundleHelp, toHelp, previewHelp, askFolder("a"), badFolder, yesHelp, password, verifying, wrongPassword, tryAgain, damaged, newer, contents(1, 2, "1 B"), absentTitle, lostTitle, preview) +
            listOf(plan(1, 2, "1 B", "a"), nothingToRestore, confirm, confirmNeeded, cancelled, restoring, adjusting, done(1, 2, "a")) +
            listOf(lineEndings(1), missingSecrets, next, notEnoughSpace("1 B", "0 B"), failed("a")) +
            NoteKind.entries.map(::note) + RestoreProblemKind.entries.map(::problem)
    }

    private fun everything(messages: ToolMessages) = with(messages) {
        val versions = listOf(VersionNeed.Unknown, VersionNeed.AtLeast(17))
        listOf(help, folderHelp, title, noProjects, noRequirements, limits) + ToolState.entries.map(::label) + versions.map { describe(Tool.JDK, it) } +
            listOf(installHelp, yesHelp, installHint, noPackageManager, toInstall("a"), confirm, confirmNeeded, cancelled, failed("a", 1), newTerminal) +
            InstallProblemKind.entries.map(::problem)
    }

    private fun everything(messages: VerifyMessages) = with(messages) {
        listOf(help, folderHelp, yesHelp, startHelp, nothing, skipped, willRun, confirm, confirmStart, confirmNeeded, cancelled, noApp, runYourself, unknownCause, said(Step.START, BuildTool.MAVEN)) +
            BuildTool.entries.map { said(Step.BUILD, it) } +
            summary(1, 2) + Step.entries.flatMap { listOf(running(it), step(it)) } + StepState.entries.map(::label) + CauseKind.entries.map { cause(Cause(it, listOf("a"))) }
    }

    private fun everything(messages: TransferMessages) = with(messages) {
        listOf(sendHelp, receiveHelp, addressHelp, noSpace("1 B"), noNetwork, cannotListen("a"), ready("1 B"), runThis, typeCode, refused("a"), otherAddresses("a"), firewall, waiting(1)) +
            listOf(connected("a"), interrupted("a"), timedOut, sent, badAddress, optionsNeeded, askCode, badCode(emptyList()), badCode(listOf("a")), notSender) +
            listOf(cannotConnect("a"), receiving("1 B"), receiveFailed, wrongCode, cannotTell)
    }

    private fun everything(messages: UpdateMessages) = with(messages) {
        listOf(help, yesHelp, versions("1", "2", "a"), upToDate("1"), confirm, confirmNeeded, cancelled, cannotCheck("a", "b"), notOffered("a")) +
            listOf(installedByHand("a"), continuesInWindow, waitingForExit, closing, pressEnter, cannotStart("a", "b"))
    }

    @Test
    fun `영어 문장에 한글이 섞이지 않는다`() {
        (everything(English) + everything(EnglishPack) + everything(EnglishUnpack) + everything(EnglishTools) + everything(EnglishVerify) + everything(EnglishTransfer) + everything(EnglishUpdate)).forEach { assertFalse(hangul in it, it) }
        listOf(Devhaul(English).test("--help"), Check(English).test("--help"), Pack(English).test("--help"), Unpack(English).test("--help"), Tools(English).test("--help"), Verify(English).test("--help"), Send(English).test("--help"), Receive(English).test("--help"), Update(English).test("--help")).forEach { assertFalse(hangul in it.output, it.output) }
    }

    @Test
    fun `한국어 문장에는 모두 한글이 있다`() {
        // stash 는 Git 용어를 그대로 쓰고 개수에만 한글이 붙는다
        (everything(Korean) + everything(KoreanPack) + everything(KoreanUnpack) + everything(KoreanTools) + everything(KoreanVerify) + everything(KoreanTransfer) + everything(KoreanUpdate)).forEach { assertTrue(hangul in it, it) }
        assertContains(Check(Korean).test("--help").output, "반납하면")
    }

    @Test
    fun `영어의 단수와 복수를 구분한다`() {
        assertEquals(listOf("1 stash", "2 stashes"), listOf(1, 2).map { English.title(Problem.Stash(it)) })
        val files = Problem.IgnoredFiles(List(7) { "f$it" })
        assertEquals("f0, f1, f2, f3, f4 and 2 more", English.detail(files))
        assertEquals("Found nothing you would lose in 0 repositories.", English.noLosses(0))
        assertEquals("Could not check 1 place. Please look there yourself", English.failures(1))
    }

    @Test
    fun `환경 변수를 먼저 보고 모르는 언어는 영어로 한다`() {
        assertEquals(Korean, messagesFor(null, Locale.KOREA))
        assertEquals(English, messagesFor("", Locale.US))
        assertEquals(English, messagesFor(null, Locale.JAPAN))
        assertEquals(English, messagesFor("en", Locale.KOREA))
        assertEquals(Korean, messagesFor("ko_KR.UTF-8", Locale.US))
        assertEquals(English, messagesFor("fr", Locale.KOREA))
    }

    @Test
    fun `Linux 에서 언어 설정이 UTF-8 이 아니면 알아낸다`() {
        assertFalse(canReadFileNames(OperatingSystem.LINUX, "ANSI_X3.4-1968"))
        assertTrue(canReadFileNames(OperatingSystem.LINUX, "UTF-8"))
        assertTrue(canReadFileNames(OperatingSystem.WINDOWS, "MS949"))
    }
}
