package com.fresh7.app.ui.navigation

/** Routes de navigation. Les identifiants sont passés en arguments de chemin. */
object Routes {
    const val DASHBOARD = "dashboard"
    const val INVENTORIES = "inventories"
    const val INVENTORY_EDIT = "inventory_edit?id={id}"
    const val PRODUCTS = "products/{inventoryId}"
    const val PRODUCT = "product/{productId}"
    const val SCAN = "scan/{inventoryId}"
    const val REPORT = "report/{inventoryId}"
    const val SETTINGS = "settings"

    const val ARG_ID = "id"
    const val ARG_INVENTORY = "inventoryId"
    const val ARG_PRODUCT = "productId"

    fun inventoryEdit(id: String? = null) = if (id == null) "inventory_edit" else "inventory_edit?id=$id"
    fun products(inventoryId: String) = "products/$inventoryId"
    fun product(productId: String) = "product/$productId"
    fun scan(inventoryId: String) = "scan/$inventoryId"
    fun report(inventoryId: String) = "report/$inventoryId"
}
