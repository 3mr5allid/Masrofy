package com.masroofy.app

data class Transaction(
    val key: String,
    val sender: String,
    val description: String,
    val amount: Double,
    val direction: Direction,
    val category: String,
    val date: Long
)

enum class Direction { INCOME, EXPENSE }
