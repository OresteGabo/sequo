package dev.orestegabo.sequo.model

import kotlinx.serialization.Serializable

@Serializable
internal data class SequoProductLibraryItem(
    val id: String,
    val name: String,
    val nameFr: String? = null,
    val brand: String? = null,
    val variant: String? = null,
    val packSummary: String? = null,
    val packType: String? = null,
    val netQuantity: Double? = null,
    val netUnit: String? = null,
    val packCount: Int? = null,
    val imageUrl: String? = null,
    val imageUrls: List<String> = emptyList(),
    val description: String? = null,
    val descriptionFr: String? = null,
    val familyId: String? = null,
    val category: String? = null,
    val subcategory: String? = null,
    val status: String = "PUBLISHED",
    val aliases: List<String> = emptyList(),
)
