package com.periscang20.app.reference

import org.junit.Assert.assertEquals
import org.junit.Test

class TableImportTest {
    @Test
    fun detectsDelimiterAndWindows1252() {
        val bytes = "EAN\tDésignation\tMarque\n3270190207924\tCrème fraîche\tElle & Vire\n".toByteArray(charset("windows-1252"))
        val t = TableImport.read(bytes)
        assertEquals('\t', t.delimiter)
        assertEquals("Windows-1252", t.charset)
        assertEquals("Crème fraîche", t.rows[0][1])
        assertEquals(listOf(ColumnRole.BARCODE, ColumnRole.NAME, ColumnRole.BRAND), TableImport.autoMap(t.header))
    }

    @Test
    fun quotedFieldsAndBom() {
        val t = TableImport.read("﻿gtin,product_name,quantity\n\"3017620422003\",\"Pâte \"\"bio\"\", 400 g\",400 g\n".toByteArray())
        assertEquals(',', t.delimiter)
        assertEquals("Pâte \"bio\", 400 g", t.rows[0][1])
        assertEquals(listOf(ColumnRole.BARCODE, ColumnRole.NAME, ColumnRole.QUANTITY), TableImport.autoMap(t.header))
    }
}
