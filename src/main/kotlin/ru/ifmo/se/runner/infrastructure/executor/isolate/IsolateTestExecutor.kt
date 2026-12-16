package ru.ifmo.se.runner.infrastructure.executor.isolate

import org.springframework.stereotype.Component
import ru.ifmo.se.runner.application.dto.TestExecutionContext
import ru.ifmo.se.runner.application.dto.TestExecutionResult
import ru.ifmo.se.runner.application.port.out.TestExecutor
import ru.ifmo.se.runner.domain.model.SubmissionVerdict
import ru.ifmo.se.runner.infrastructure.RunnerProperties
import java.util.concurrent.ArrayBlockingQueue

@Component
class IsolateTestExecutor(
    private val commandRunner: IsolateCommandRunner,
    runnerProperties: RunnerProperties,
) : TestExecutor {
    private val availableSlots =
        ArrayBlockingQueue<Int>(runnerProperties.concurrency).apply {
            addAll(0 until runnerProperties.concurrency)
        }

    override fun execute(context: TestExecutionContext): TestExecutionResult {
        val slot = availableSlots.take()
        return try {
            executeInSlot(slot, context)
        } finally {
            availableSlots.put(slot)
        }
    }

    private fun executeInSlot(
        slot: Int,
        context: TestExecutionContext,
    ): TestExecutionResult {
        val compileBoxId = slot * 2
        val runBoxId = slot * 2 + 1
        val lang = context.language

        if (lang.compileCommand.isNullOrBlank()) {
            return runTests(runBoxId, context) { runBoxPath ->
                commandRunner.writeFileToBox(runBoxPath, lang.sourceFilename, context.solutionSource)
            }
        }

        return withBox(compileBoxId) { compileBoxPath ->
            commandRunner.writeFileToBox(compileBoxPath, lang.sourceFilename, context.solutionSource)

            if (!compile(compileBoxId, compileBoxPath, lang.compileCommand)) {
                return@withBox TestExecutionResult(SubmissionVerdict.COMPILATION_ERROR)
            }

            runTests(runBoxId, context) { runBoxPath ->
                commandRunner.copyBoxContents(compileBoxPath, runBoxPath)
            }
        } ?: TestExecutionResult(SubmissionVerdict.RUNTIME_ERROR)
    }

    private fun compile(
        boxId: Int,
        boxPath: String,
        command: String,
    ): Boolean {
        val args =
            buildList {
                addAll(
                    listOf(
                        "--box-id=$boxId",
                        "--cg",
                        "--wall-time=30",
                        "--meta=$boxPath/compile_meta.txt",
                    ),
                )
                addAll(COMMON_RUN_ARGS)
                addAll(listOf("--run", "--"))
                addAll(command.trim().split("\\s+".toRegex()))
            }
        return commandRunner.execute(args).exitCode == 0
    }

    private fun runTests(
        boxId: Int,
        context: TestExecutionContext,
        prepareBox: (String) -> Unit,
    ): TestExecutionResult {
        val runCmd =
            context.language.runCommand
                .trim()
                .split("\\s+".toRegex())
        val timeLimitSec = (context.timeLimit.toDouble() / 1000.0).coerceAtLeast(0.1)
        val memoryLimitKb = context.memoryLimit * 1024
        var maxTimeMs = 0
        var maxMemoryKb = 0

        for ((index, test) in context.tests.withIndex()) {
            val verdict =
                withBox(boxId) { boxPath ->
                    prepareBox(boxPath)

                    val metaFile = "meta_$index.txt"
                    val args =
                        listOf(
                            "--box-id=$boxId",
                            "--cg",
                            "--time=$timeLimitSec",
                            "--wall-time=${timeLimitSec * 2}",
                            "--cg-mem=$memoryLimitKb",
                            "--meta=$boxPath/$metaFile",
                        ) + COMMON_RUN_ARGS + listOf("--run", "--") + runCmd

                    val result = commandRunner.execute(args, stdin = test.input)
                    val meta =
                        commandRunner
                            .readFileFromBox(boxPath, metaFile)
                            ?.toString(Charsets.UTF_8)
                            ?.let { IsolateMeta.parse(it) } ?: IsolateMeta()

                    maxTimeMs = maxOf(maxTimeMs, (meta.time * 1000).toInt())
                    maxMemoryKb = maxOf(maxMemoryKb, meta.memoryKb)

                    resolveVerdict(meta, result.stdout, test.expectedOutput, memoryLimitKb) ?: SubmissionVerdict.OK
                } ?: return TestExecutionResult(SubmissionVerdict.RUNTIME_ERROR)

            if (verdict != SubmissionVerdict.OK) {
                return TestExecutionResult(verdict, maxTimeMs, maxMemoryKb)
            }
        }

        return TestExecutionResult(SubmissionVerdict.OK, maxTimeMs, maxMemoryKb)
    }

    private fun resolveVerdict(
        meta: IsolateMeta,
        stdout: String,
        expected: ByteArray,
        memoryLimitKb: Int,
    ): SubmissionVerdict? =
        when {
            meta.status == "TO" -> SubmissionVerdict.TIME_LIMIT
            meta.oomKilled || meta.status == "MO" || meta.memoryKb > memoryLimitKb -> SubmissionVerdict.MEMORY_LIMIT
            meta.status in setOf("RE", "SG") || meta.exitCode != 0 -> SubmissionVerdict.RUNTIME_ERROR
            stdout.normalize() != expected.normalize() -> SubmissionVerdict.WRONG_ANSWER
            else -> null
        }

    private inline fun <T> withBox(
        boxId: Int,
        block: (String) -> T,
    ): T? {
        val init = initBox(boxId)
        if (init.exitCode != 0) return null
        return try {
            block(init.stdout.trim())
        } finally {
            commandRunner.execute(listOf("--box-id=$boxId", "--cg", "--cleanup"))
        }
    }

    private fun initBox(boxId: Int): CommandResult {
        val init = commandRunner.execute(listOf("--box-id=$boxId", "--cg", "--init"))
        if (init.exitCode == 0) return init
        commandRunner.execute(listOf("--box-id=$boxId", "--cg", "--cleanup"))
        return commandRunner.execute(listOf("--box-id=$boxId", "--cg", "--init"))
    }

    private fun String.normalize() = trim().replace("\r\n", "\n")

    private fun ByteArray.normalize() = toString(Charsets.UTF_8).normalize()

    private companion object {
        private val COMMON_RUN_ARGS =
            listOf(
                "--processes=64",
                "--fsize=65536",
                "--stack=65536",
                "--dir=/etc/alternatives:maybe",
                "--env=PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
                "--env=HOME=/tmp",
            )
    }
}
