package ru.ifmo.se.runner.infrastructure.executor.isolate

import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Component
import java.io.File

@Component
@ConditionalOnProperty(name = ["runner.isolate.mode"], havingValue = "native", matchIfMissing = true)
class NativeIsolateCommandRunner(
    @Value("\${runner.isolate.command-timeout-ms}")
    commandTimeoutMs: Long,
) : AbstractIsolateCommandRunner(commandTimeoutMs) {
    override fun execute(
        args: List<String>,
        stdin: ByteArray?,
    ): CommandResult = runCommand(listOf("isolate") + args, stdin)

    override fun writeFileToBox(
        boxPath: String,
        filename: String,
        content: ByteArray,
    ) {
        File(boxDir(boxPath), filename).writeBytes(content)
    }

    override fun readFileFromBox(
        boxPath: String,
        filename: String,
    ): ByteArray? {
        val fileInRoot = File(boxPath, filename)
        val fileInBox = File(File(boxPath, "box"), filename)
        return when {
            fileInRoot.exists() -> fileInRoot.readBytes()
            fileInBox.exists() -> fileInBox.readBytes()
            else -> null
        }
    }

    override fun copyBoxContents(
        sourceBoxPath: String,
        targetBoxPath: String,
    ) {
        val src = boxDir(sourceBoxPath).path
        val dst = boxDir(targetBoxPath).path
        val result = runCommand(listOf("sh", "-c", "cp -a '$src/.' '$dst/' && chmod -R a+rX '$dst'"), stdin = null)
        check(result.exitCode == 0) { "Failed to copy files between isolate boxes: ${result.stderr}" }
    }

    private fun boxDir(boxPath: String) = if (File(boxPath, "box").isDirectory) File(boxPath, "box") else File(boxPath)
}
