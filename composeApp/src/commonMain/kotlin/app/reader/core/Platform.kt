package app.reader.core

interface Platform {
    val name: String
}

expect fun currentPlatform(): Platform
