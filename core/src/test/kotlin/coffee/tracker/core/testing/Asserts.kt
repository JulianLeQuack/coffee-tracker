package coffee.tracker.core.testing

import org.junit.jupiter.api.Assertions

fun <T> assertEquals(expected: T, actual: T, message: String? = null) = Assertions.assertEquals(expected, actual, message)
fun assertEquals(expected: Long, actual: Long, message: String? = null) = Assertions.assertEquals(expected, actual, message)
fun assertNotEquals(unexpected: Any?, actual: Any?) = Assertions.assertNotEquals(unexpected, actual)
fun assertTrue(actual: Boolean, message: String? = null) = Assertions.assertTrue(actual, message)
fun assertFalse(actual: Boolean, message: String? = null) = Assertions.assertFalse(actual, message)
fun assertNull(actual: Any?) = Assertions.assertNull(actual)

inline fun <reified T : Any> assertIs(value: Any?): T {
    Assertions.assertTrue(value is T) { "Expected ${T::class.simpleName} but was $value" }
    return value as T
}
