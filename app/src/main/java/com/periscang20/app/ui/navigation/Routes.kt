package com.periscang20.app.ui.navigation

/** Routes de navigation. Les identifiants sont passés en arguments de chemin. */
object Routes {
    const val DASHBOARD = "dashboard"
    const val INVENTORIES = "inventories"
    const val INVENTORY_EDIT = "inventory_edit?id={id}"
    const val PRODUCTS = "products/{inventoryId}"
    const val PRODUCT = "product/{productId}"
    const val SCAN = "scan/{inventoryId}?code={code}"
    const val REPORT = "report/{inventoryId}"
    const val SETTINGS = "settings"
    const val CATALOG = "catalog"
    const val CATALOG_SCAN = "catalog_scan"
    const val REFERENCE = "reference"
    const val CATALOG_ITEM = "catalog_item?id={id}"

    const val ARG_ID = "id"
    const val ARG_INVENTORY = "inventoryId"
    const val ARG_PRODUCT = "productId"
    const val ARG_CODE = "code"

    fun inventoryEdit(id: String? = null) = if (id == null) "inventory_edit" else "inventory_edit?id=$id"
    fun products(inventoryId: String) = "products/$inventoryId"
    fun product(productId: String) = "product/$productId"
    fun scan(inventoryId: String, code: String? = null) =
        if (code == null) "scan/$inventoryId" else "scan/$inventoryId?code=${android.net.Uri.encode(code)}"
    fun report(inventoryId: String) = "report/$inventoryId"
    fun catalogItem(id: String? = null) = if (id == null) "catalog_item" else "catalog_item?id=$id"
}
