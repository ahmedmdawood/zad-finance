package com.ahmed.zad

import androidx.room.withTransaction

internal suspend fun editCategoryAndUsage(db: ZadDatabase, oldName: String, name: String, icon: String) = db.withTransaction {
    val dao = db.dao()
    val old = requireNotNull(dao.categoryByName(oldName)) { "الفئة مش موجودة" }
    val newName = name.trim()
    require(newName.isNotBlank() && icon.isNotBlank()) { "اكتب اسم ورمز الفئة" }
    if (newName == oldName) {
        dao.updateCategory(old.copy(icon = icon.trim()))
    } else {
        require(newName !in EXPENSE_CATEGORIES && dao.categoryByName(newName) == null && dao.budgetByCategory(newName) == null) {
            "فيه فئة أو ميزانية بالاسم ده"
        }
        dao.insertCategory(old.copy(name = newName, icon = icon.trim()))
        dao.renameTransactionCategory(oldName, newName)
        dao.budgetByCategory(oldName)?.let { budget ->
            dao.deleteBudget(oldName)
            dao.insertBudget(budget.copy(category = newName))
        }
        dao.deleteCategory(oldName)
    }
}
