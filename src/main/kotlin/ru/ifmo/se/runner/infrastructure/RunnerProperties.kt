package ru.ifmo.se.runner.infrastructure

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "runner")
data class RunnerProperties(
    val concurrency: Int,
)
