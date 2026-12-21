package com.yusufteker.planora.feature.home.domain.use_case

import com.yusufteker.planora.feature.home.domain.repository.PlanRepository
import com.yusufteker.planora.shared.api.TaskType
import com.yusufteker.planora.shared.api.extractBaseTaskId
import io.ktor.http.Url
import kotlinx.coroutines.flow.firstOrNull

sealed class DeepLinkResult {
    data class NavigateToEvent(
        val eventId: String? = null,
        val planRoomId: String? = null,
        val sharedTitle: String? = null,
        val sharedNote: String? = null,
        val sharedDate: Long? = null,
        val sharedSender: String? = null
    ) : DeepLinkResult()

    data class NavigateToTask(
        val taskId: String? = null,
        val sharedTitle: String? = null,
        val sharedNote: String? = null,
        val sharedDate: Long? = null,
        val sharedSender: String? = null
    ) : DeepLinkResult()

    data class NavigateToNote(
        val noteId: String? = null,
        val sharedNote: String? = null,
        val sharedSender: String? = null
    ) : DeepLinkResult()

    data class NavigateToRoom(
        val roomId: String
    ) : DeepLinkResult()

    data class NavigateToCalendar(
        val dateString: String? = null
    ) : DeepLinkResult()

    data object NavigateToPlanRooms : DeepLinkResult()

    data object NavigateToPremium : DeepLinkResult()

    data object InvalidOrIgnored : DeepLinkResult()
}

class ProcessDeepLinkUseCase(
    private val planRepository: PlanRepository
) {
    suspend operator fun invoke(deepLinkUrl: String): DeepLinkResult {
        if (deepLinkUrl.isEmpty()) return DeepLinkResult.InvalidOrIgnored

        try {
            val url = Url(deepLinkUrl)
            val isPlanoraShare = url.protocol.name == "planora" && url.host == "share"
            val isPlanoraDirectTask = url.protocol.name == "planora" && (url.host == "todo" || url.host == "task")
            val isPlanoraPremium = url.protocol.name == "planora" && url.host == "premium"
            val pathSegments = url.rawSegments.filter { it.isNotEmpty() }
            val isHttpScheme = (url.protocol.name == "http" || url.protocol.name == "https") &&
                               (url.host == "planora.yusufteker.com" || url.host == "pulse.yusufteker.com") &&
                               pathSegments.firstOrNull() == "share"

            if (!isPlanoraShare && !isPlanoraDirectTask && !isPlanoraPremium && !isHttpScheme) {
                return DeepLinkResult.InvalidOrIgnored
            }

            val type = when {
                isPlanoraDirectTask -> "task"
                isPlanoraPremium -> "premium"
                isHttpScheme -> pathSegments.getOrNull(1) ?: ""
                else -> pathSegments.firstOrNull() ?: ""
            }
            val title = url.parameters["title"]
            val rawItems = url.parameters["items"]
            val note = url.parameters["note"] ?: rawItems?.split(";")?.filter { it.isNotBlank() }?.joinToString("\n") { "• $it" }
            val dateString = url.parameters["date"]
            val date = dateString?.toLongOrNull()
            val sender = url.parameters["sender"]
            
            val eventId = url.parameters["eventId"]
            val taskId = url.parameters["taskId"]
            val roomId = url.parameters["roomId"]

            return when (type) {
                "event" -> {
                    val resolvedRoomId = if (roomId == null && !eventId.isNullOrBlank()) {
                        val matched = planRepository.observeAllTasks().firstOrNull()?.find {
                            it.id == eventId || it.id == eventId.extractBaseTaskId()
                        }
                        matched?.sharedRoomIds?.firstOrNull()
                    } else {
                        roomId
                    }
                    DeepLinkResult.NavigateToEvent(
                        eventId = eventId,
                        planRoomId = resolvedRoomId,
                        sharedTitle = title,
                        sharedNote = note,
                        sharedDate = date,
                        sharedSender = sender
                    )
                }
                "joinEvent" -> {
                    // Logic to join the event automatically
                    if (eventId != null && roomId != null) {
                        try {
                            planRepository.joinTask(taskId = eventId, roomId = roomId)
                        } catch (e: Exception) {
                            io.github.aakira.napier.Napier.w("Failed to join task via deep link: ${e.message}")
                        }
                    }
                    DeepLinkResult.NavigateToEvent(
                        eventId = eventId,
                        planRoomId = roomId,
                        sharedSender = sender
                    )
                }
                "task" -> {
                    if (!taskId.isNullOrBlank()) {
                        val matched = planRepository.observeAllTasks().firstOrNull()?.find {
                            it.id == taskId || it.id == taskId.extractBaseTaskId()
                        }
                        if (matched?.type == TaskType.EVENT) {
                            return DeepLinkResult.NavigateToEvent(
                                eventId = taskId,
                                planRoomId = roomId ?: matched.sharedRoomIds.firstOrNull(),
                                sharedTitle = title,
                                sharedNote = note,
                                sharedDate = date,
                                sharedSender = sender
                            )
                        }
                    }
                    DeepLinkResult.NavigateToTask(
                        taskId = taskId,
                        sharedTitle = title,
                        sharedNote = note,
                        sharedDate = date,
                        sharedSender = sender
                    )
                }
                "note" -> {
                    DeepLinkResult.NavigateToNote(
                        sharedNote = note,
                        sharedSender = sender
                    )
                }
                "calendar" -> {
                    DeepLinkResult.NavigateToCalendar(dateString = url.parameters["date"])
                }
                "roomInvite" -> {
                    DeepLinkResult.NavigateToPlanRooms
                }
                "room", "joinRoom" -> {
                    if (roomId != null) {
                        DeepLinkResult.NavigateToRoom(roomId = roomId)
                    } else {
                        DeepLinkResult.NavigateToPlanRooms
                    }
                }
                "premium" -> DeepLinkResult.NavigateToPremium
                else -> DeepLinkResult.InvalidOrIgnored
            }
        } catch (e: Exception) {
            io.github.aakira.napier.Napier.w("Error parsing deep link in UseCase: ${e.message}")
            return DeepLinkResult.InvalidOrIgnored
        }
    }
}
