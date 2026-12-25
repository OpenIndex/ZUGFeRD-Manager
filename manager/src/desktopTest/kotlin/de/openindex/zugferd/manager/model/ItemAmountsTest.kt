/*
 * Copyright (c) 2024-2025 Andreas Rudolph <andy@openindex.de>.
 *
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */

package de.openindex.zugferd.manager.model

import de.openindex.zugferd.manager.utils.formatPrice
import java.math.BigDecimal
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import org.mustangproject.Invoice as MustangInvoice
import org.mustangproject.ZUGFeRD.TransactionCalculator

class ItemAmountsTest {
    private fun assertMatchesMustang(items: List<Item>) {
        val amounts = items.calculateAmounts()
        val mustangInvoice = MustangInvoice().setCurrency("EUR")
        items.forEach { item ->
            val built = item.build()
            if (built != null) {
                mustangInvoice.addItem(built)
            }
        }
        val calc = TransactionCalculator(mustangInvoice)
        assertEquals(calc.taxBasis, BigDecimal.valueOf(amounts.netTotal).setScale(2))
        assertEquals(calc.grandTotal.subtract(calc.taxBasis), BigDecimal.valueOf(amounts.taxTotal).setScale(2))
        assertEquals(calc.grandTotal, BigDecimal.valueOf(amounts.grossTotal).setScale(2))
    }

    @Test
    fun halfCentVatRoundsGrossConsistentlyWithXml() {
        val prev = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            val item = Item(
                product = Product(name = "Consulting", unit = "H87", vatPercent = 19.0),
                quantity = 1.0,
                price = 522.50,
            )
            assertEquals(522.50, item.totalNetPrice)
            assertEquals(99.28, item.tax)
            assertEquals(621.78, item.totalGrossPrice)
            assertEquals("522,50 €", item.totalNetPrice.formatPrice("EUR").replace('\u00A0', ' '))
            assertEquals("99,28 €", item.tax.formatPrice("EUR").replace('\u00A0', ' '))
            assertEquals("621,78 €", item.totalGrossPrice.formatPrice("EUR").replace('\u00A0', ' '))

            val totals = listOf(item).calculateAmounts()
            assertEquals(522.50, totals.netTotal)
            assertEquals(99.28, totals.taxTotal)
            assertEquals(621.78, totals.grossTotal)
            assertMatchesMustang(listOf(item))
        } finally {
            Locale.setDefault(prev)
        }
    }

    @Test
    fun multiLineAndMixedVatTotalsMatchMustangCalculator() {
        val items = listOf(
            Item(product = Product(name = "A", unit = "H87", vatPercent = 19.0), quantity = 3.0, price = 12.35),
            Item(product = Product(name = "B", unit = "H87", vatPercent = 7.0), quantity = 1.0, price = 8.15),
        )
        val totals = items.calculateAmounts()
        assertEquals(45.20, totals.netTotal)
        assertEquals(7.61, totals.taxTotal)
        assertEquals(52.81, totals.grossTotal)
        assertMatchesMustang(items)
    }

    @Test
    fun twoHalfCentItemsGroupVatBeforeRounding() {
        val items = listOf(
            Item(product = Product(name = "Line 1", unit = "H87", vatPercent = 19.0), quantity = 1.0, price = 522.50),
            Item(product = Product(name = "Line 2", unit = "H87", vatPercent = 19.0), quantity = 1.0, price = 522.50),
        )
        val totals = items.calculateAmounts()
        assertEquals(1045.00, totals.netTotal)
        assertEquals(198.55, totals.taxTotal)
        assertEquals(1243.55, totals.grossTotal)
        assertMatchesMustang(items)
    }

    @Test
    fun emptyAndZeroVatItemsReturnExactAmounts() {
        assertEquals(InvoiceAmounts(0.0, 0.0, 0.0), emptyList<Item>().calculateAmounts())
        val zeroVat = listOf(
            Item(product = Product(name = "Exempt", unit = "H87", vatPercent = 0.0, taxCategoryCode = "E"), quantity = 2.0, price = 49.99),
        )
        val totals = zeroVat.calculateAmounts()
        assertEquals(99.98, totals.netTotal)
        assertEquals(0.0, totals.taxTotal)
        assertEquals(99.98, totals.grossTotal)
        assertMatchesMustang(zeroVat)
    }
}
