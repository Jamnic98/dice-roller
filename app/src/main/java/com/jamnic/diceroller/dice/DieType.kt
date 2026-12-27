package com.jamnic.diceroller.dice

/**
 * All supported die types. Data only: face count and label.
 * Mesh/geometry for each type lives in [com.jamnic.diceroller.geometry.Polyhedra].
 */
enum class DieType(val faceCount: Int, val label: String) {
    D4(4, "D4"),
    D6(6, "D6"),
    D8(8, "D8"),
    D10(10, "D10"),
    D12(12, "D12"),
    D20(20, "D20"),
    D100(100, "D100"),
}
