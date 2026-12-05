package app.pocketkit.engine

import java.security.SecureRandom

private val secureRandom = SecureRandom()

actual fun secureRandomSource(): RandomSource = RandomSource { bytes -> secureRandom.nextBytes(bytes) }
