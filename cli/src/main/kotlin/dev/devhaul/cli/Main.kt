package dev.devhaul.cli

import com.github.ajalt.clikt.core.main
import com.github.ajalt.clikt.core.subcommands

fun main(args: Array<String>) {
    val messages = messagesFor()
    Devhaul(messages).subcommands(Check(messages)).main(args)
}
