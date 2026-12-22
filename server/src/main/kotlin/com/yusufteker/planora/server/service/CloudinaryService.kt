package com.yusufteker.planora.server.service

import com.cloudinary.Cloudinary
import com.cloudinary.utils.ObjectUtils
import io.github.cdimascio.dotenv.Dotenv
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

object CloudinaryService {

    private val dotenv = Dotenv.configure().ignoreIfMissing().load()

    private val cloudinary = Cloudinary(
        ObjectUtils.asMap(
            "cloud_name", System.getenv("CLOUDINARY_CLOUD_NAME") ?: dotenv["CLOUDINARY_CLOUD_NAME"],
            "api_key", System.getenv("CLOUDINARY_API_KEY") ?: dotenv["CLOUDINARY_API_KEY"],
            "api_secret", System.getenv("CLOUDINARY_API_SECRET") ?: dotenv["CLOUDINARY_API_SECRET"],
            "secure", true
        )
    )

    /**
     * Uploads an image byte array to Cloudinary and returns the secure URL.
     */
    suspend fun uploadProfileImage(imageBytes: ByteArray, userId: Int): String {
        return withContext(Dispatchers.IO) {
            // Generate a unique filename
            val publicId = "planora_user_${userId}_${UUID.randomUUID()}"
            
            // Upload to Cloudinary in the "profile_pictures" folder
            val uploadResult = cloudinary.uploader().upload(
                imageBytes,
                ObjectUtils.asMap(
                    "public_id", publicId,
                    "folder", "profile_pictures",
                    "overwrite", true,
                    "resource_type", "image"
                )
            )

            // Return the secure URL
            val secureUrl = uploadResult["secure_url"] as? String
            secureUrl ?: throw Exception("Cloudinary did not return a secure_url")
        }
    }
    /**
     * Uploads an image byte array to Cloudinary for a Plan Room and returns the secure URL.
     */
    suspend fun uploadRoomImage(imageBytes: ByteArray, roomId: String): String {
        return withContext(Dispatchers.IO) {
            val publicId = "planora_room_${roomId}_${UUID.randomUUID()}"
            val uploadResult = cloudinary.uploader().upload(
                imageBytes,
                ObjectUtils.asMap(
                    "public_id", publicId,
                    "folder", "room_pictures",
                    "overwrite", true,
                    "resource_type", "image"
                )
            )
            val secureUrl = uploadResult["secure_url"] as? String
            secureUrl ?: throw Exception("Cloudinary did not return a secure_url")
        }
    }

    /**
     * Uploads a moment photo byte array to Cloudinary for a shared Room Event and returns the secure URL.
     *
     * @param imageBytes Raw JPEG/PNG image bytes to upload.
     * @param taskId The unique identifier of the event.
     * @return The Cloudinary HTTPS secure URL for the uploaded photo.
     */
    suspend fun uploadEventPhoto(imageBytes: ByteArray, taskId: String): String {
        return withContext(Dispatchers.IO) {
            val publicId = "planora_event_${taskId}_${UUID.randomUUID()}"
            val uploadResult = cloudinary.uploader().upload(
                imageBytes,
                ObjectUtils.asMap(
                    "public_id", publicId,
                    "folder", "event_photos",
                    "overwrite", true,
                    "resource_type", "image"
                )
            )
            val secureUrl = uploadResult["secure_url"] as? String
            secureUrl ?: throw Exception("Cloudinary did not return a secure_url")
        }
    }

    /**
     * Uploads a cover photo for a shared Room Finance goal/purpose to Cloudinary.
     *
     * @param imageBytes Raw JPEG/PNG image bytes to upload.
     * @param goalId The unique identifier of the finance goal.
     * @return The Cloudinary HTTPS secure URL for the uploaded photo.
     */
    suspend fun uploadFinanceGoalImage(imageBytes: ByteArray, goalId: String): String {
        return withContext(Dispatchers.IO) {
            val publicId = "planora_finance_goal_${goalId}_${UUID.randomUUID()}"
            val uploadResult = cloudinary.uploader().upload(
                imageBytes,
                ObjectUtils.asMap(
                    "public_id", publicId,
                    "folder", "finance_goal_photos",
                    "overwrite", true,
                    "resource_type", "image"
                )
            )
            val secureUrl = uploadResult["secure_url"] as? String
            secureUrl ?: throw Exception("Cloudinary did not return a secure_url")
        }
    }

    /**
     * Extracts public_id from secure URL and deletes it from Cloudinary.
     */
    suspend fun deleteImageByUrl(url: String) {
        withContext(Dispatchers.IO) {
            try {
                // Example URL: https://res.cloudinary.com/cloud_name/image/upload/v1234/profile_pictures/planora_user_1_uuid.jpg
                val uploadIndex = url.indexOf("/upload/")
                if (uploadIndex != -1) {
                    val afterUpload = url.substring(uploadIndex + 8)
                    val firstSlashIndex = afterUpload.indexOf("/")
                    if (firstSlashIndex != -1) {
                        val pathWithExtension = afterUpload.substring(firstSlashIndex + 1)
                        val lastDotIndex = pathWithExtension.lastIndexOf(".")
                        val publicId = if (lastDotIndex != -1) pathWithExtension.substring(0, lastDotIndex) else pathWithExtension
                        
                        cloudinary.uploader().destroy(publicId, ObjectUtils.emptyMap())
                    }
                }
            } catch (e: Exception) {
                System.err.println("Failed to delete old image from Cloudinary: ${e.message}")
            }
        }
    }
}
