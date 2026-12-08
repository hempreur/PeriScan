package com.periscang20.app

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasAnyDescendant
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.periscang20.app.domain.model.DateType
import com.periscang20.app.domain.model.NewProduct
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.time.LocalDate

/**
 * Parcours visuel de l'application sur émulateur avec de vraies données en base.
 * Les captures sont enregistrées dans le stockage de l'application (récupérées par la CI)
 * et le test échoue si un écran plante.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class ScreenshotTour {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val outDir = File(context.filesDir, "screens").apply { mkdirs() }

    private fun shot(name: String) {
        rule.waitForIdle()
        Thread.sleep(600)
        rule.waitForIdle()
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        File(outDir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun waitText(text: String, substring: Boolean = false) =
        rule.waitUntil(10_000) { rule.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun tour() {
        val c = (context.applicationContext as PeriScanApplication).container
        val today = LocalDate.now()
        runBlocking {
            val shelves = mapOf("Jambon" to "Charcuterie", "Yaourt" to "Crèmerie", "Fromage" to "Crèmerie", "Crème" to "Crèmerie",
                "Beurre" to "Crèmerie", "Poulet" to "Traiteur", "Salade" to "Traiteur", "Lait" to "Crèmerie", "Steak" to "Boucherie LS")
            val inv = c.inventories.create("CONTRÔLE SEMAINE 49", today.minusDays(2), today.plusDays(4))
            c.settings.setActiveInventory(inv.id)
            c.settings.addUser("Sophie – Crèmerie"); c.settings.addUser("Julien – Rayon frais")
            val items = listOf(
                "Yaourt nature x4" to 3L, "Jambon blanc 4 tranches" to 1L, "Fromage de chèvre" to 3L,
                "Crème fraîche épaisse" to 1L, "Beurre doux 250 g" to 2L, "Poulet rôti" to -1L,
                "Salade composée" to 0L, "Lait demi-écrémé" to 9L, "Steak haché 5%" to 0L,
            )
            items.forEach { (name, offset) ->
                val shelf = shelves.entries.first { name.startsWith(it.key) }.value
                val item = c.catalog.add(name, name.uppercase(), shelf, DateType.DLC, null)
                c.products.add(
                    inv.id,
                    NewProduct(name, "$name\nA consommer jusqu'au : ${today.plusDays(offset)}", today.plusDays(offset), DateType.DLC, Instant.now(), null, null, item.id, shelf),
                )
            }
        }

        waitText("SCANNER UN PRODUIT")
        shot("01_tableau_de_bord")

        rule.onNode(hasScrollAction()).performScrollToNode(hasText("LISTE DES PRODUITS"))
        rule.onNodeWithText("LISTE DES PRODUITS").performSemanticsAction(SemanticsActions.OnClick)
        waitText("Produits")
        shot("02_liste_produits")

        rule.onNodeWithText("Jambon blanc 4 tranches").performSemanticsAction(SemanticsActions.OnClick)
        waitText("Détail du produit")
        shot("03_detail_produit")
        rule.onNodeWithContentDescription("Retour").performSemanticsAction(SemanticsActions.OnClick)
        waitText("Produits")
        rule.onNodeWithContentDescription("Retour").performSemanticsAction(SemanticsActions.OnClick)

        waitText("GÉNÉRER LE PDF")
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("GÉNÉRER LE PDF"))
        rule.onNodeWithText("GÉNÉRER LE PDF").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(30_000) { rule.onAllNodes(hasText("APERÇU", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        shot("04_rapport_pdf")
        rule.onNodeWithContentDescription("Retour").performSemanticsAction(SemanticsActions.OnClick)

        waitText("SCANNER UN PRODUIT")
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("SCANNER UN PRODUIT"))
        rule.onNodeWithText("SCANNER UN PRODUIT").performSemanticsAction(SemanticsActions.OnClick)
        Thread.sleep(3000)
        shot("05_scanner")
        rule.onNodeWithContentDescription("Saisie manuelle").performSemanticsAction(SemanticsActions.OnClick)
        waitText("VALIDATION")
        shot("06_validation")
        rule.onNodeWithContentDescription("Retour").performSemanticsAction(SemanticsActions.OnClick)
        waitText("Quitter", substring = true)
        rule.onNodeWithText("Quitter").performSemanticsAction(SemanticsActions.OnClick)

        waitText("SCANNER UN PRODUIT")
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("HISTORIQUE DES INVENTAIRES"))
        rule.onNodeWithText("HISTORIQUE DES INVENTAIRES").performSemanticsAction(SemanticsActions.OnClick)
        waitText("Historique des inventaires")
        shot("07_historique")
        rule.onNode(hasClickAction() and hasAnyDescendant(hasText("Nouvel inventaire")), useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
        waitText("CRÉER L'INVENTAIRE")
        shot("08_nouvel_inventaire")
        rule.onNodeWithContentDescription("Retour").performSemanticsAction(SemanticsActions.OnClick)
        waitText("Historique des inventaires")
        rule.onNodeWithContentDescription("Retour").performSemanticsAction(SemanticsActions.OnClick)

        waitText("SCANNER UN PRODUIT")
        rule.onNode(hasScrollAction()).performScrollToIndex(0)
        rule.onNodeWithContentDescription("Paramètres").performSemanticsAction(SemanticsActions.OnClick)
        waitText("Paramètres")
        shot("09_parametres")
        rule.onNode(hasScrollAction() and hasAnyDescendant(hasText("Gérer les bases de référence"))).performScrollToNode(hasText("Gérer les bases de référence"))
        rule.onNodeWithText("Gérer les bases de référence").performSemanticsAction(SemanticsActions.OnClick)
        waitText("TÉLÉCHARGER LE PACK")
        shot("15_bases_reference")
        rule.onNodeWithContentDescription("Retour").performSemanticsAction(SemanticsActions.OnClick)
        waitText("Gérer les bases de référence")
        rule.onNodeWithContentDescription("Retour").performSemanticsAction(SemanticsActions.OnClick)

        waitText("SCANNER UN PRODUIT")
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("VOIR"))
        rule.onNodeWithText("VOIR").performSemanticsAction(SemanticsActions.OnClick)
        waitText("Base produits")
        shot("10_base_produits")
        rule.onNodeWithContentDescription("Retour").performSemanticsAction(SemanticsActions.OnClick)

        waitText("SCANNER UN PRODUIT")
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("AJOUTER DES ÉTIQUETTES"))
        rule.onNodeWithText("AJOUTER DES ÉTIQUETTES").performSemanticsAction(SemanticsActions.OnClick)
        Thread.sleep(3000)
        shot("11_constituer_base")
        rule.onNodeWithContentDescription("Saisie manuelle").performSemanticsAction(SemanticsActions.OnClick)
        waitText("NOUVELLE FICHE PRODUIT")
        shot("12_nouvelle_fiche")
        rule.onNodeWithContentDescription("Retour").performSemanticsAction(SemanticsActions.OnClick)
        waitText("Quitter", substring = true)
        rule.onNodeWithText("Quitter").performSemanticsAction(SemanticsActions.OnClick)

        // PDA Honeywell : mode scanner intégré, code reçu de la gâchette depuis le tableau de bord.
        runBlocking { c.settings.setScannerMode(com.periscang20.app.scanner.ScannerMode.HARDWARE) }
        waitText("SCANNER UN PRODUIT")
        rule.onNode(hasScrollAction()).performScrollToIndex(0)
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("SCANNER UN PRODUIT"))
        rule.onNodeWithText("SCANNER UN PRODUIT").performSemanticsAction(SemanticsActions.OnClick)
        waitText("Appuyez sur la gâchette de scan")
        shot("13_attente_gachette")
        val jambon = runBlocking { c.catalog.getAll().first { it.name.startsWith("Jambon") } }
        runBlocking { c.catalog.update(jambon.copy(barcode = "3270190207924", priceCents = 289)) }
        c.scanner.publish(com.periscang20.app.scanner.ScanInput("3270190207924", com.periscang20.app.scanner.ScanInput.Source.HONEYWELL))
        waitText("VALIDATION")
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("Reconnu", substring = true)).fetchSemanticsNodes().isNotEmpty() ||
            rule.onAllNodes(hasText("Produit de la base", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        shot("14_scan_gachette_reconnu")
    }
}
