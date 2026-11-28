package ru.ifmo.se.runner

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.runApplication
import ru.ifmo.se.runner.infrastructure.RunnerProperties

@SpringBootApplication
@EnableConfigurationProperties(RunnerProperties::class)
class Application

fun main(args: Array<String>) {
    runApplication<Application>(*args)
}
