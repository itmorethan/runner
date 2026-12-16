package ru.ifmo.se.runner.infrastructure.executor.isolate

import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Component
import java.util.concurrent.CompletableFuture

@Component
@ConditionalOnProperty(name = ["runner.isolate.mode"], havingValue = "docker")
class DockerIsolateCommandRunner(
    @Value("\${runner.isolate.docker.container}")
    private val containerName: String,
    @Value("\${runner.isolate.command-timeout-ms}")
    commandTimeoutMs: Long,
) : AbstractIsolateCommandRunner(commandTimeoutMs) {
    override fun execute(
        args: List<String>,
        stdin: ByteArray?,
    ): CommandResult = runCommand(listOf("docker", "exec", "-i", containerName, "isolate") + args, stdin)

    override fun writeFileToBox(
        boxPath: String,
        filename: String,
        content: ByteArray,
    ) {
        val targetDir = boxDir(boxPath)
        val process = ProcessBuilder("docker", "exec", "-i", containerName, "sh", "-c", "cat > '$targetDir/$filename'").start()
        process.outputStream.use { it.write(content) }
        check(process.awaitCompletion()) { "Timed out writing file to isolate box" }
    }

    override fun readFileFromBox(
        boxPath: String,
        filename: String,
    ): ByteArray? {
        val script = "cat '$boxPath/$filename' 2>/dev/null || cat '$boxPath/box/$filename' 2>/dev/null"
        val process = ProcessBuilder("docker", "exec", "-i", containerName, "sh", "-c", script).start()
        val bytes = CompletableFuture.supplyAsync { process.inputStream.use { it.readAllBytes() } }
        return if (process.awaitCompletion() && process.exitValue() == 0) bytes.get() else null
    }

    override fun copyBoxContents(
        sourceBoxPath: String,
        targetBoxPath: String,
    ) {
        val src = boxDir(sourceBoxPath)
        val dst = boxDir(targetBoxPath)
        val result =
            runCommand(
                listOf("docker", "exec", containerName, "sh", "-c", "cp -a '$src/.' '$dst/' && chmod -R a+rX '$dst'"),
                stdin = null,
            )
        check(result.exitCode == 0) { "Failed to copy files between isolate boxes: ${result.stderr}" }
    }

    private fun boxDir(boxPath: String) = if (boxPath.endsWith("/box")) boxPath else "$boxPath/box"
}
