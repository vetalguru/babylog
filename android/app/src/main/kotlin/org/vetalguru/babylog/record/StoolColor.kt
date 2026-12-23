package org.vetalguru.babylog.record

/**
 * Stool colours a diaper record can carry. White, gray, red and black are
 * worth showing to the pediatrician (pale stool can mean a liver problem,
 * red or black can mean blood; black is expected only for the first days
 * after birth), as the AAP's healthychildren.org explains.
 */
object StoolColor {
    val ALL = listOf("yellow", "green", "brown", "orange", "black", "red", "white", "gray")
    private val SHOW_DOCTOR = setOf("black", "red", "white", "gray")

    fun showDoctor(color: String?): Boolean = color in SHOW_DOCTOR
}
