package com.wallosapp.core

/** One running subscription, as far as its categories' totals go. */
class CategoryCost(
    val price: Double,
    val cycle: Cycle,
    val frequency: Int,
    val currencyId: Long,
    /** Units per one of the main currency. */
    val rate: Double?,
    val categoryIds: List<Long>,
)

data class CategoryTotal(val amount: Double, val currencyId: Long)

/**
 * The monthly total of each category, as the web list's headings have it: a cost is split across its
 * categories, one-time purchases do not count, and it is in the main currency. A category holding a
 * currency without a rate is totalled in that currency when all of it is in it, and left out when
 * currencies are mixed, as that sum would be wrong. A rate of exactly 1 is the placeholder a new
 * currency starts with, so it does not count as one.
 */
fun categoryTotals(costs: List<CategoryCost>, mainCurrencyId: Long): Map<Long, CategoryTotal> {
    val shares = costs.filter { it.cycle.recurring }
        .flatMap { cost -> cost.categoryIds.map { it to cost } }
        .groupBy({ it.first }, { it.second })
    return shares.mapNotNull { (category, inside) ->
        fun monthly(cost: CategoryCost, price: Double) =
            pricePerMonth(price, cost.cycle, cost.frequency) / cost.categoryIds.size
        fun converted(cost: CategoryCost) =
            if (cost.currencyId == mainCurrencyId) cost.price
            else cost.rate?.takeIf { it != 1.0 }?.let { toMainCurrency(cost.price, it) }
        val total = if (inside.all { converted(it) != null }) {
            CategoryTotal(inside.sumOf { monthly(it, converted(it)!!) }, mainCurrencyId)
        } else {
            inside.map { it.currencyId }.distinct().singleOrNull()
                ?.let { only -> CategoryTotal(inside.sumOf { monthly(it, it.price) }, only) }
        }
        total?.let { category to it }
    }.toMap()
}
