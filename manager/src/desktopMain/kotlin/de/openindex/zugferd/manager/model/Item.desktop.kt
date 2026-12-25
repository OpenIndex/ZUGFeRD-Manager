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

import de.openindex.zugferd.manager.utils.trimToNull
import java.math.BigDecimal
import java.math.RoundingMode
import org.mustangproject.Item as _Item

private val ONE_HUNDRED = BigDecimal(100)
private val ZERO_SCALED = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)

private fun lineNetDecimal(
    quantity: Double,
    price: Double,
): BigDecimal {
    if (!quantity.isFinite() || !price.isFinite()) {
        return ZERO_SCALED
    }
    val scaledQuantity = BigDecimal.valueOf(quantity).setScale(2, RoundingMode.HALF_EVEN)
    val scaledPrice = BigDecimal.valueOf(price).setScale(2, RoundingMode.HALF_EVEN)
    return scaledQuantity.multiply(scaledPrice).setScale(2, RoundingMode.HALF_UP)
}

private fun vatRateDecimal(vatPercent: Double): BigDecimal {
    if (!vatPercent.isFinite()) {
        return BigDecimal.ZERO.setScale(1, RoundingMode.HALF_EVEN)
    }
    return BigDecimal.valueOf(vatPercent).setScale(1, RoundingMode.HALF_EVEN)
}

actual fun calculateItemNet(
    quantity: Double,
    price: Double,
): Double = lineNetDecimal(quantity, price).toDouble()

actual fun calculateItemTax(
    quantity: Double,
    price: Double,
    vatPercent: Double,
): Double {
    val net = lineNetDecimal(quantity, price)
    val rate = vatRateDecimal(vatPercent)
    return net.multiply(rate).divide(ONE_HUNDRED, 2, RoundingMode.HALF_UP).toDouble()
}

actual fun calculateItemGross(
    quantity: Double,
    price: Double,
    vatPercent: Double,
): Double {
    val net = lineNetDecimal(quantity, price)
    val rate = vatRateDecimal(vatPercent)
    val tax = net.multiply(rate).divide(ONE_HUNDRED, 2, RoundingMode.HALF_UP)
    return net.add(tax).toDouble()
}

actual fun List<Item>.calculateAmounts(): InvoiceAmounts {
    if (isEmpty()) {
        return InvoiceAmounts(netTotal = 0.0, taxTotal = 0.0, grossTotal = 0.0)
    }

    val netByTaxGroup = linkedMapOf<Pair<String, BigDecimal>, BigDecimal>()
    var netTotal = ZERO_SCALED
    for (item in this) {
        val lineNet = lineNetDecimal(item.quantity, item.price)
        netTotal = netTotal.add(lineNet)
        val taxCategory = item.product?.taxCategoryCode?.trimToNull() ?: TaxCategory.NORMAL_TAX.code
        val vatRate = vatRateDecimal(item.product?.vatPercent ?: 0.0)
        val key = taxCategory to vatRate
        netByTaxGroup[key] = (netByTaxGroup[key] ?: ZERO_SCALED).add(lineNet)
    }

    var taxTotal = ZERO_SCALED
    for ((key, groupNet) in netByTaxGroup) {
        val groupTax = groupNet.multiply(key.second).divide(ONE_HUNDRED, 2, RoundingMode.HALF_UP)
        taxTotal = taxTotal.add(groupTax)
    }

    return InvoiceAmounts(
        netTotal = netTotal.toDouble(),
        taxTotal = taxTotal.toDouble(),
        grossTotal = netTotal.add(taxTotal).toDouble(),
    )
}

fun Item.build(): _Item? =
    _Item()
        .setProduct(product?.build())
        .setQuantity(quantity.toBigDecimal().setScale(2, RoundingMode.HALF_EVEN))
        .setPrice(price.toBigDecimal().setScale(2, RoundingMode.HALF_EVEN))
        .let { item ->
            val n = notes?.trimToNull()
            if (n != null) {
                item.addNote(notes)
            }

            item
        }
        .takeIf { it.product != null }
