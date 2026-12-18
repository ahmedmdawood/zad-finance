package com.ahmed.zad

/**
 * Drawn icons for every place an emoji used to be. Storage never changes: a custom category keeps
 * whatever string it already had, and this map decides what gets drawn (unknown values fall back).
 */
internal val presetCategoryIcons: Map<String, Int> = mapOf(
    "أكل" to R.drawable.ic_cat_food,
    "مواصلات" to R.drawable.ic_cat_transport,
    "تسوق" to R.drawable.ic_cat_shopping,
    "فواتير" to R.drawable.ic_cat_bills,
    "صحة" to R.drawable.ic_cat_health,
    "تعليم" to R.drawable.ic_cat_education,
    "ترفيه" to R.drawable.ic_cat_fun,
    "قهوة" to R.drawable.ic_cat_coffee,
    "بيت" to R.drawable.ic_cat_home,
    "شغل" to R.drawable.ic_cat_work,
    "هدايا" to R.drawable.ic_cat_gift,
    "ادخار" to R.drawable.ic_cat_savings,
    "موبايل" to R.drawable.ic_cat_phone,
    "هدوم" to R.drawable.ic_cat_clothes,
    "عربية" to R.drawable.ic_cat_car,
    "سفر" to R.drawable.ic_cat_travel,
)

/** Legacy emoji strings already stored in user data, mapped to the drawn equivalent. */
internal val legacyCategoryIcons: Map<String, Int> = mapOf(
    "🍔" to R.drawable.ic_cat_food, "🍕" to R.drawable.ic_cat_food, "🍞" to R.drawable.ic_cat_food,
    "☕" to R.drawable.ic_cat_coffee, "🍵" to R.drawable.ic_cat_coffee,
    "🚌" to R.drawable.ic_cat_transport, "🚕" to R.drawable.ic_cat_car, "⛽" to R.drawable.ic_cat_car,
    "🛒" to R.drawable.ic_cat_shopping, "🛍" to R.drawable.ic_cat_shopping,
    "💡" to R.drawable.ic_cat_bills, "🧾" to R.drawable.ic_cat_bills,
    "💊" to R.drawable.ic_cat_health, "🏥" to R.drawable.ic_cat_health,
    "📚" to R.drawable.ic_cat_education, "✏" to R.drawable.ic_cat_education,
    "🎮" to R.drawable.ic_cat_fun, "🎬" to R.drawable.ic_cat_fun,
    "🏠" to R.drawable.ic_cat_home, "🏡" to R.drawable.ic_cat_home,
    "💼" to R.drawable.ic_cat_work, "🎁" to R.drawable.ic_cat_gift,
    "🏦" to R.drawable.ic_cat_savings, "💰" to R.drawable.ic_cat_savings,
    "📱" to R.drawable.ic_cat_phone, "👕" to R.drawable.ic_cat_clothes,
    "✈" to R.drawable.ic_cat_travel, "📦" to R.drawable.ic_cat_generic,
)

/** Which drawn icon stands for a category: its stored pick first, then the preset name, then the generic box. */
internal fun categoryIconRes(category: String, stored: String? = null): Int {
    stored?.let { value ->
        presetCategoryIcons[value]?.let { return it }
        legacyCategoryIcons[value]?.let { return it }
    }
    return presetCategoryIcons[category] ?: R.drawable.ic_cat_generic
}

internal fun transactionTypeIconRes(type: String, category: String, stored: String? = null): Int = when (type) {
    "EXPENSE" -> categoryIconRes(category, stored)
    "INCOME" -> R.drawable.ic_type_income
    "TRANSFER" -> R.drawable.ic_type_transfer
    "DEBT_GIVEN", "DEBT_COLLECTED", "DEBT_BORROWED", "DEBT_REPAID" -> R.drawable.ic_type_debt
    "CARD_PURCHASE", "CARD_PAYMENT" -> R.drawable.ic_type_card
    else -> R.drawable.ic_sparkle
}

/** The picker offers drawn icons only; the chosen key is stored in the category's existing icon field. */
internal val categoryPickerIcons: List<Pair<String, Int>> = listOf(
    "أكل" to R.drawable.ic_cat_food,
    "قهوة" to R.drawable.ic_cat_coffee,
    "مواصلات" to R.drawable.ic_cat_transport,
    "عربية" to R.drawable.ic_cat_car,
    "تسوق" to R.drawable.ic_cat_shopping,
    "فواتير" to R.drawable.ic_cat_bills,
    "صحة" to R.drawable.ic_cat_health,
    "تعليم" to R.drawable.ic_cat_education,
    "ترفيه" to R.drawable.ic_cat_fun,
    "بيت" to R.drawable.ic_cat_home,
    "شغل" to R.drawable.ic_cat_work,
    "هدايا" to R.drawable.ic_cat_gift,
    "ادخار" to R.drawable.ic_cat_savings,
    "موبايل" to R.drawable.ic_cat_phone,
    "هدوم" to R.drawable.ic_cat_clothes,
    "سفر" to R.drawable.ic_cat_travel,
    "أخرى" to R.drawable.ic_cat_generic,
)
