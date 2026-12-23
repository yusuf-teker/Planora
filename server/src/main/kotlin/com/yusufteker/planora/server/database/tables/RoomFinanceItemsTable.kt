package com.yusufteker.planora.server.database.tables

import org.jetbrains.exposed.dao.Entity
import org.jetbrains.exposed.dao.EntityClass
import org.jetbrains.exposed.dao.id.EntityID
import org.jetbrains.exposed.dao.id.IdTable
import org.jetbrains.exposed.sql.Column
import org.jetbrains.exposed.sql.ReferenceOption

/**
 * Exposed table definition for `room_finance_goals`.
 *
 * Stores shared financial purposes / goals (e.g., "Yatırım", "Tatil") belonging to a Plan Room,
 * with an optional [targetAmount] for tracking progress percentage.
 */
object RoomFinanceGoalsTable : IdTable<String>("room_finance_goals") {
    override val id: Column<EntityID<String>> = varchar("id", 100).entityId()
    val roomId = varchar("room_id", 100).references(PlanRoomsTable.id, onDelete = ReferenceOption.CASCADE).nullable()
    val name = varchar("name", 100)
    val targetAmount = double("target_amount").nullable()
    val currency = varchar("currency", 10).default("TRY")
    val imageUrl = varchar("image_url", 500).nullable()
    val createdBy = integer("created_by").references(UsersTable.id)
    val createdAt = long("created_at")
    val updatedAt = long("updated_at")

    override val primaryKey = PrimaryKey(id)
}

/**
 * Exposed DAO entity representing a shared finance purpose / goal in a Plan Room.
 */
class RoomFinanceGoalEntity(id: EntityID<String>) : Entity<String>(id) {
    companion object : EntityClass<String, RoomFinanceGoalEntity>(RoomFinanceGoalsTable)

    var roomId by RoomFinanceGoalsTable.roomId
    var name by RoomFinanceGoalsTable.name
    var targetAmount by RoomFinanceGoalsTable.targetAmount
    var currency by RoomFinanceGoalsTable.currency
    var imageUrl by RoomFinanceGoalsTable.imageUrl
    var createdBy by RoomFinanceGoalsTable.createdBy
    var createdAt by RoomFinanceGoalsTable.createdAt
    var updatedAt by RoomFinanceGoalsTable.updatedAt
}

/**
 * Exposed table definition for `room_finance_items`.
 *
 * Stores shared financial assets and savings items (e.g., stocks, FX, cash) belonging to a Plan Room,
 * grouped by purpose/category (e.g., "Yatırım", "Tatil") with manual estimated total values.
 */
object RoomFinanceItemsTable : IdTable<String>("room_finance_items") {
    override val id: Column<EntityID<String>> = varchar("id", 100).entityId()
    val roomId = varchar("room_id", 100).references(PlanRoomsTable.id, onDelete = ReferenceOption.CASCADE).nullable()
    val category = varchar("category", 100)
    val title = varchar("title", 150)
    val quantity = double("quantity").default(0.0)
    val unit = varchar("unit", 30).default("adet")
    val estimatedValue = double("estimated_value").default(0.0)
    val currency = varchar("currency", 10).default("TRY")
    val note = text("note").nullable()
    val colorHex = varchar("color_hex", 20).nullable()
    val createdBy = integer("created_by").references(UsersTable.id)
    val updatedBy = integer("updated_by").references(UsersTable.id)
    val createdAt = long("created_at")
    val updatedAt = long("updated_at")

    override val primaryKey = PrimaryKey(id)
}

/**
 * Exposed DAO entity representing a single shared finance item in a Plan Room.
 */
class RoomFinanceItemEntity(id: EntityID<String>) : Entity<String>(id) {
    companion object : EntityClass<String, RoomFinanceItemEntity>(RoomFinanceItemsTable)

    var roomId by RoomFinanceItemsTable.roomId
    var category by RoomFinanceItemsTable.category
    var title by RoomFinanceItemsTable.title
    var quantity by RoomFinanceItemsTable.quantity
    var unit by RoomFinanceItemsTable.unit
    var estimatedValue by RoomFinanceItemsTable.estimatedValue
    var currency by RoomFinanceItemsTable.currency
    var note by RoomFinanceItemsTable.note
    var colorHex by RoomFinanceItemsTable.colorHex
    var createdBy by RoomFinanceItemsTable.createdBy
    var updatedBy by RoomFinanceItemsTable.updatedBy
    var createdAt by RoomFinanceItemsTable.createdAt
    var updatedAt by RoomFinanceItemsTable.updatedAt
}
