package dev.silkagent.app.feature.git

import dev.silkagent.app.core.model.AgentPermissionMode
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitLogicTest {

    @Test
    fun parseGitHubRemoteSupportsHttpsScpAndSsh() {
        assertEquals(
            GitHubRepoRef("shuo67713-stack", "SilkAgent"),
            GitLogic.parseGitHubRemote("https://github.com/shuo67713-stack/SilkAgent.git"),
        )
        assertEquals(
            GitHubRepoRef("owner", "repo"),
            GitLogic.parseGitHubRemote("https://github.com/owner/repo"),
        )
        assertEquals(
            GitHubRepoRef("owner", "repo"),
            GitLogic.parseGitHubRemote("git@github.com:owner/repo.git"),
        )
        assertEquals(
            GitHubRepoRef("owner", "repo"),
            GitLogic.parseGitHubRemote("ssh://git@github.com/owner/repo.git"),
        )
    }

    @Test
    fun parseGitHubRemoteRejectsNonGitHubAndMalformed() {
        assertNull(GitLogic.parseGitHubRemote(null))
        assertNull(GitLogic.parseGitHubRemote(""))
        assertNull(GitLogic.parseGitHubRemote("https://gitlab.com/owner/repo.git"))
        assertNull(GitLogic.parseGitHubRemote("https://github.com/onlyowner"))
        assertNull(GitLogic.parseGitHubRemote("not a url"))
    }

    @Test
    fun repoDirNameFromUrlCleansSuffixAndUnsafeChars() {
        assertEquals("SilkAgent", GitLogic.repoDirNameFromUrl("https://github.com/a/SilkAgent.git"))
        assertEquals("repo", GitLogic.repoDirNameFromUrl("git@github.com:a/repo.git"))
        assertEquals("my-repo", GitLogic.repoDirNameFromUrl("https://github.com/a/my repo.git"))
        assertEquals("repo", GitLogic.repoDirNameFromUrl(""))
    }

    @Test
    fun sanitizeDirNameRejectsTraversal() {
        assertEquals("my-repo", GitLogic.sanitizeDirName("my-repo"))
        assertNull(GitLogic.sanitizeDirName("../outside"))
        assertNull(GitLogic.sanitizeDirName("a/b"))
        assertNull(GitLogic.sanitizeDirName(".."))
        assertNull(GitLogic.sanitizeDirName("  "))
    }

    @Test
    fun isInsideRootAllowsRootAndChildrenOnly() {
        val root = Files.createTempDirectory("silkcode-git").toFile()
        assertTrue(GitLogic.isInsideRoot(root, root))
        assertTrue(GitLogic.isInsideRoot(root, File(root, "repo/.git")))
        assertFalse(GitLogic.isInsideRoot(root, File(root, "../outside")))
        assertFalse(GitLogic.isInsideRoot(root, File("/etc")))
    }

    @Test
    fun branchNameValidation() {
        assertTrue(GitLogic.isValidBranchName("feature/git-panel"))
        assertTrue(GitLogic.isValidBranchName("silkcode-v0.1"))
        assertFalse(GitLogic.isValidBranchName(""))
        assertFalse(GitLogic.isValidBranchName("bad branch"))
        assertFalse(GitLogic.isValidBranchName("../evil"))
        assertFalse(GitLogic.isValidBranchName("/leading"))
        assertFalse(GitLogic.isValidBranchName("trailing.lock"))
    }

    @Test
    fun commitMessageValidation() {
        assertNull(GitLogic.validateCommitMessage("feat: git panel"))
        assertEquals("提交信息不能为空", GitLogic.validateCommitMessage("  "))
    }

    @Test
    fun approvalPolicyMatchesThreeModes() {
        assertEquals(
            GitApprovalDecision.DENY,
            GitApprovalPolicy.decision(AgentPermissionMode.READ_ONLY),
        )
        assertEquals(
            GitApprovalDecision.ASK,
            GitApprovalPolicy.decision(AgentPermissionMode.REQUIRE_APPROVAL),
        )
        assertEquals(
            GitApprovalDecision.ALLOW,
            GitApprovalPolicy.decision(AgentPermissionMode.FULL_ACCESS),
        )
    }

    @Test
    fun credentialsToStringRedactsToken() {
        val text = GitCredentials(username = "someone", token = "ghp_secretvalue").toString()
        assertFalse(text.contains("ghp_secretvalue"))
        assertTrue(text.contains("***"))
    }

    @Test
    fun prJsonBuildAndResponseParse() {
        val json = GitHubApi.buildPrJson("标题", "说明", "feature/x", "main", draft = true)
        assertTrue(json.contains("\"title\":\"标题\""))
        assertTrue(json.contains("\"head\":\"feature/x\""))
        assertTrue(json.contains("\"base\":\"main\""))
        assertTrue(json.contains("\"draft\":true"))

        val outcome = GitHubApi.parsePrResponse(
            """{"number":42,"html_url":"https://github.com/a/b/pull/42","title":"标题","state":"open"}""",
        )
        assertEquals(42, outcome.number)
        assertEquals("https://github.com/a/b/pull/42", outcome.htmlUrl)
        assertEquals("open", outcome.state)
    }

    @Test
    fun errorMessageExtraction() {
        assertEquals(
            "Validation Failed",
            GitHubApi.extractErrorMessage("""{"message":"Validation Failed","errors":[]}"""),
        )
        assertEquals("plain error", GitHubApi.extractErrorMessage("plain error"))
    }
}
