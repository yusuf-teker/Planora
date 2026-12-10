package com.yusufteker.planora.server.database.tables

import org.jetbrains.exposed.dao.Entity
import org.jetbrains.exposed.dao.EntityClass
import org.jetbrains.exposed.dao.id.EntityID
import org.jetbrains.exposed.dao.id.IdTable
import org.jetbrains.exposed.sql.Column
import org.jetbrains.exposed.sql.javatime.timestamp
import java.time.Instant

/**
 * Exposed table mapping for per-app remote subscription plans & pricing (`subscription_plans`).
 */
object SubscriptionPlansTable : IdTable<String>("subscription_plans") {
    override val id: Column<EntityID<String>> = varchar("id", 100).entityId()
    override val primaryKey = PrimaryKey(id)

    val appId = varchar("app_id", 50)
    val name = varchar("name", 120)
    val priceText = varchar("price_text", 100)
    val priceAmount = double("price_amount")
    val currency = varchar("currency", 20).default("₺")
    val period = varchar("period", 20).default("MONTHLY")
    val discountPercentage = integer("discount_percentage").default(0)
    val isPopular = bool("is_popular").default(false)
    val description = text("description").default("")
    val originalPriceText = varchar("original_price_text", 100).nullable()
    val isLimitedTimeOffer = bool("is_limited_time_offer").default(false)
    val offerBadgeText = varchar("offer_badge_text", 150).nullable()
    val storeOfferId = varchar("store_offer_id", 150).nullable()
    val isActive = bool("is_active").default(true)
    val sortOrder = integer("sort_order").default(0)
    val updatedAt = timestamp("updated_at").clientDefault { Instant.now() }
}

class SubscriptionPlanEntity(id: EntityID<String>) : Entity<String>(id) {
    companion object : EntityClass<String, SubscriptionPlanEntity>(SubscriptionPlansTable)

    var appId by SubscriptionPlansTable.appId
    var name by SubscriptionPlansTable.name
    var priceText by SubscriptionPlansTable.priceText
    var priceAmount by SubscriptionPlansTable.priceAmount
    var currency by SubscriptionPlansTable.currency
    var period by SubscriptionPlansTable.period
    var discountPercentage by SubscriptionPlansTable.discountPercentage
    var isPopular by SubscriptionPlansTable.isPopular
    var description by SubscriptionPlansTable.description
    var originalPriceText by SubscriptionPlansTable.originalPriceText
    var isLimitedTimeOffer by SubscriptionPlansTable.isLimitedTimeOffer
    var offerBadgeText by SubscriptionPlansTable.offerBadgeText
    var storeOfferId by SubscriptionPlansTable.storeOfferId
    var isActive by SubscriptionPlansTable.isActive
    var sortOrder by SubscriptionPlansTable.sortOrder
    var updatedAt by SubscriptionPlansTable.updatedAt
}
