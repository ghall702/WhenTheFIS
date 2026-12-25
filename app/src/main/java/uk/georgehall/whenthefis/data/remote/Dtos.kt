package uk.georgehall.whenthefis.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Every response is wrapped as { data } or { error, code }. */
@Serializable
data class Envelope<T>(val data: T)

@Serializable
data class ApiErrorBody(val error: String = "Error", val code: String = "server_error")

@Serializable
data class LoginRequest(val email: String, val password: String)

@Serializable
data class RefreshRequest(@SerialName("refresh_token") val refreshToken: String)

@Serializable
data class SignupRequest(val email: String, val password: String, @SerialName("display_name") val displayName: String)

@Serializable
data class EmailRequest(val email: String)

@Serializable
data class LogoutRequest(@SerialName("device_id") val deviceId: String? = null)

@Serializable
data class AuthResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_at") val expiresAt: Long? = null,
    val profile: ProfileDto? = null,
    val isAdmin: Boolean = false,
)

@Serializable
data class SignupResponse(val status: String)

@Serializable
data class OkResponse(val ok: Boolean = true, val unread: Int? = null)

@Serializable
data class ConfigDto(
    @SerialName("api_version") val apiVersion: String = "",
    @SerialName("min_android_version") val minAndroidVersion: Int = 1,
    val timezone: String = "Europe/London",
    val today: String = "",
    @SerialName("now_minutes") val nowMinutes: Int = 0,
    @SerialName("server_time") val serverTime: String? = null,
    /** Optional server features, e.g. { "reminder_repeat": true }. Missing means off. */
    val features: kotlinx.serialization.json.JsonObject? = null,
    val assignees: AssigneesDto? = null,
)

@Serializable
data class HouseholdAssigneeDto(
    val label: String = "Household",
    @SerialName("assignee_type") val assigneeType: String = "either",
    @SerialName("assignee_id") val assigneeId: String? = null,
    val column: String = "shared",
)

@Serializable
data class AssigneesDto(val household: HouseholdAssigneeDto? = null, @SerialName("allow_both") val allowBoth: Boolean = true)

/** GET /sync: a cheap "has anything changed?" check. */
@Serializable
data class SyncDto(
    val stamp: String = "",
    @SerialName("tasks_changed_at") val tasksChangedAt: String? = null,
    @SerialName("completions_changed_at") val completionsChangedAt: String? = null,
    val today: String? = null,
    @SerialName("server_time") val serverTime: String? = null,
    @SerialName("poll_seconds") val pollSeconds: Int = 60,
)

/** Server-computed counts on /today, after the person filter. */
@Serializable
data class CountsDto(val outstanding: Int = 0, val overdue: Int = 0, val done: Int = 0)

@Serializable
data class PersonCountsDto(val id: String, val name: String = "", val outstanding: Int = 0, val overdue: Int = 0, val done: Int = 0)

@Serializable
data class TodaySummaryDto(val all: CountsDto = CountsDto(), val shared: CountsDto = CountsDto(), val people: List<PersonCountsDto> = emptyList())

@Serializable
data class ArchiveItemDto(
    val id: String,
    @SerialName("task_id") val taskId: String,
    val title: String = "",
    @SerialName("due_date") val dueDate: String,
    @SerialName("profile_id") val profileId: String? = null,
    @SerialName("completed_by") val completedBy: String? = null,
    @SerialName("completed_at") val completedAt: String? = null,
    val kind: String = "task",
    @SerialName("assignee_type") val assigneeType: String? = null,
    val repeats: Boolean = false,
    @SerialName("recurrence_text") val recurrenceText: String? = null,
    @SerialName("task_archived") val taskArchived: Boolean = false,
)

@Serializable
data class ArchivePage(val items: List<ArchiveItemDto> = emptyList(), val total: Int = 0, val limit: Int = 50, val offset: Int = 0)

@Serializable
data class ProfileDto(
    val id: String,
    val email: String? = null,
    @SerialName("display_name") val displayName: String = "",
    val colour: String = "slate",
    val approved: Boolean = true,
    val disabled: Boolean = false,
    @SerialName("in_household") val inHousehold: Boolean = true,
    @SerialName("notify_enabled") val notifyEnabled: Boolean = true,
    @SerialName("quiet_start") val quietStart: String? = null,
    @SerialName("quiet_end") val quietEnd: String? = null,
    @SerialName("summary_time") val summaryTime: String? = null,
    @SerialName("evening_check_time") val eveningCheckTime: String? = null,
    @SerialName("notify_activity") val notifyActivity: Boolean = true,
    @SerialName("include_either") val includeEither: Boolean = true,
)

@Serializable
data class MeDto(val profile: ProfileDto? = null, val isAdmin: Boolean = false)

@Serializable
data class PersonDto(
    val id: String,
    @SerialName("display_name") val displayName: String = "",
    val colour: String = "slate",
    val email: String? = null,
    /** false for shared accounts such as the kitchen display: never an assignee or a column. */
    @SerialName("in_household") val inHousehold: Boolean = true,
)

@Serializable
data class CategoryDto(
    val id: String,
    val name: String,
    val colour: String = "slate",
    @SerialName("is_private") val isPrivate: Boolean = false,
    val sort: Int = 0,
)

@Serializable
data class RecurrenceDto(
    val type: String = "none",
    val days: List<Int>? = null,
    val interval: Int? = null,
    val unit: String? = null,
)

@Serializable
data class StepDto(
    val id: String? = null,
    @SerialName("task_id") val taskId: String? = null,
    val title: String,
    val sort: Int = 0,
)

@Serializable
data class TransferDto(
    val id: String,
    @SerialName("task_id") val taskId: String,
    @SerialName("to_id") val toId: String,
    @SerialName("from_date") val fromDate: String,
    @SerialName("until_date") val untilDate: String,
)

@Serializable
data class TaskDto(
    val id: String,
    val title: String,
    val notes: String? = null,
    @SerialName("category_id") val categoryId: String? = null,
    @SerialName("assignee_type") val assigneeType: String = "person",
    @SerialName("assignee_id") val assigneeId: String? = null,
    @SerialName("waiting_on_id") val waitingOnId: String? = null,
    val recurrence: RecurrenceDto = RecurrenceDto(),
    @SerialName("start_date") val startDate: String,
    @SerialName("due_time") val dueTime: String? = null,
    @SerialName("end_date") val endDate: String? = null,
    @SerialName("reminder_minutes") val reminderMinutes: Int? = null,
    /** Minutes relative to due_time; null = the person's defaults, [] = none. Preferred over reminder_minutes. */
    @SerialName("reminder_offsets") val reminderOffsets: List<Int>? = null,
    /** Repeat reminders until done, every 60 / 120 / 180 minutes; null = off. */
    @SerialName("reminder_repeat_minutes") val reminderRepeatMinutes: Int? = null,
    @SerialName("pause_from") val pauseFrom: String? = null,
    @SerialName("pause_until") val pauseUntil: String? = null,
    val kind: String = "task",
    val archived: Boolean = false,
    val steps: List<StepDto> = emptyList(),
    @SerialName("recurrence_text") val recurrenceText: String? = null,
    @SerialName("next_due") val nextDue: String? = null,
    val transfers: List<TransferDto>? = null,
    @SerialName("upcoming_dates") val upcomingDates: List<String>? = null,
    /** Good Stuff: only ever true on appointments. Leisure is never guessed from anything else. */
    @SerialName("is_good_stuff") val isGoodStuff: Boolean = false,
    @SerialName("display_on_idle") val displayOnIdle: Boolean = false,
    val revision: Int? = null,
    /** A one-off that has been ticked. Repeating tasks are never complete. */
    @SerialName("is_complete") val isComplete: Boolean = false,
    @SerialName("effective_reminder_offsets") val effectiveReminderOffsets: List<Int>? = null,
    @SerialName("will_remind") val willRemind: Boolean? = null,
    /** Ready to show, e.g. "1 hour before" or "No reminder set: a due time alone does not send one". */
    @SerialName("reminder_text") val reminderText: String? = null,
    /** On POST /tasks: look-alike tasks that already existed. */
    @SerialName("similar_tasks") val similarTasks: List<SimilarTaskDto>? = null,
)

/** A look-alike task from GET /tasks/similar or a create response. Lenient: only what the warning needs. */
@Serializable
data class SimilarTaskDto(
    val id: String,
    val title: String = "",
    @SerialName("assignee_type") val assigneeType: String? = null,
    @SerialName("assignee_id") val assigneeId: String? = null,
    @SerialName("start_date") val startDate: String? = null,
    @SerialName("next_due") val nextDue: String? = null,
)

/** One tick box on the checklist (a task occurrence, or one per person for "both" tasks). */
@Serializable
data class SlotDto(
    val key: String,
    val column: String = "shared",
    val kind: String = "task",
    val notes: String? = null,
    @SerialName("category_id") val categoryId: String? = null,
    @SerialName("category_name") val categoryName: String? = null,
    @SerialName("category_colour") val categoryColour: String? = null,
    @SerialName("owner_colour") val ownerColour: String? = null,
    @SerialName("waiting_on_id") val waitingOnId: String? = null,
    @SerialName("waiting_on") val waitingOn: String? = null,
    @SerialName("reminder_minutes") val reminderMinutes: Int? = null,
    val steps: List<String> = emptyList(),
    @SerialName("recurrence_text") val recurrenceText: String? = null,
    @SerialName("status_label") val statusLabel: String? = null,
    @SerialName("task_id") val taskId: String,
    val title: String,
    @SerialName("due_date") val dueDate: String,
    @SerialName("due_time") val dueTime: String? = null,
    @SerialName("owner_id") val ownerId: String? = null,
    val owner: String? = null,
    @SerialName("assignee_type") val assigneeType: String = "person",
    val status: String = "todo",
    val completed: Boolean = false,
    @SerialName("completed_by") val completedBy: String? = null,
    @SerialName("completed_at") val completedAt: String? = null,
    @SerialName("is_good_stuff") val isGoodStuff: Boolean = false,
    @SerialName("display_on_idle") val displayOnIdle: Boolean = false,
)

@Serializable
data class TodayDto(
    val date: String,
    val done: Int = 0,
    val total: Int = 0,
    val today: List<SlotDto> = emptyList(),
    val overdue: List<SlotDto> = emptyList(),
    val upcoming: List<SlotDto> = emptyList(),
    val summary: TodaySummaryDto? = null,
)

@Serializable
data class RangeDayDto(val date: String, val items: List<SlotDto> = emptyList())

@Serializable
data class ServerInfoDto(
    val today: String,
    @SerialName("now_minutes") val nowMinutes: Int = 0,
    val timezone: String = "Europe/London",
    @SerialName("api_version") val apiVersion: String = "",
)

@Serializable
data class BootstrapDto(
    val me: MeDto,
    val people: List<PersonDto> = emptyList(),
    val categories: List<CategoryDto> = emptyList(),
    val tasks: List<TaskDto> = emptyList(),
    val transfers: List<TransferDto> = emptyList(),
    val today: TodayDto,
    @SerialName("unread_notifications") val unreadNotifications: Int = 0,
    val server: ServerInfoDto? = null,
)

@Serializable
data class CompleteRequest(
    @SerialName("due_date") val dueDate: String,
    @SerialName("profile_id") val profileId: String? = null,
    /** Household person who actually did it (kitchen display); omitted = the signed-in account. */
    @SerialName("completed_by") val completedBy: String? = null,
)

/** GET /me/notification-settings-link: one-time sign-in link to the website's notification settings. */
@Serializable
data class NotificationSettingsLinkDto(
    val url: String? = null,
    @SerialName("signed_in") val signedIn: Boolean = false,
    @SerialName("expires_in_seconds") val expiresInSeconds: Int? = null,
)

@Serializable
data class TransferRequest(
    @SerialName("to_id") val toId: String,
    @SerialName("from_date") val fromDate: String? = null,
    @SerialName("until_date") val untilDate: String? = null,
    val permanent: Boolean? = null,
)

@Serializable
data class DeviceRequest(
    @SerialName("fcm_token") val fcmToken: String,
    @SerialName("device_name") val deviceName: String? = null,
    @SerialName("app_version") val appVersion: String? = null,
    @SerialName("os_version") val osVersion: String? = null,
    @SerialName("reminders_enabled") val remindersEnabled: Boolean? = null,
)

@Serializable
data class DevicePatch(
    @SerialName("device_name") val deviceName: String? = null,
    @SerialName("reminders_enabled") val remindersEnabled: Boolean? = null,
    val enabled: Boolean? = null,
    @SerialName("fcm_token") val fcmToken: String? = null,
    @SerialName("app_version") val appVersion: String? = null,
    @SerialName("os_version") val osVersion: String? = null,
)

@Serializable
data class DeviceDto(
    val id: String,
    @SerialName("device_name") val deviceName: String? = null,
    @SerialName("app_version") val appVersion: String? = null,
    @SerialName("os_version") val osVersion: String? = null,
    val enabled: Boolean = true,
    @SerialName("reminders_enabled") val remindersEnabled: Boolean = true,
    @SerialName("failure_count") val failureCount: Int = 0,
    @SerialName("last_error") val lastError: String? = null,
    @SerialName("last_seen_at") val lastSeenAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("fcm_token_suffix") val fcmTokenSuffix: String? = null,
)

@Serializable
data class DeviceTestResult(
    @SerialName("notification_id") val notificationId: String? = null,
    @SerialName("push_configured") val pushConfigured: Boolean = false,
    val status: String? = null,
)

@Serializable
data class NotificationDto(
    val id: String,
    val type: String,
    @SerialName("task_id") val taskId: String? = null,
    @SerialName("due_date") val dueDate: String? = null,
    val title: String = "",
    val body: String = "",
    val status: String? = null,
    @SerialName("sent_at") val sentAt: String? = null,
    @SerialName("read_at") val readAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class NotificationsPage(val items: List<NotificationDto> = emptyList(), val unread: Int = 0)

@Serializable
data class ReadRequest(val ids: List<String>? = null, val all: Boolean? = null)

@Serializable
data class SnoozeRequest(
    @SerialName("task_id") val taskId: String,
    @SerialName("due_date") val dueDate: String,
    @SerialName("profile_id") val profileId: String? = null,
    val minutes: Int = 15,
)

@Serializable
data class SnoozeResponse(@SerialName("send_at") val sendAt: String? = null)

@Serializable
data class CopilotAttachment(val name: String, val type: String, val dataUrl: String)

@Serializable
data class CopilotMessage(val role: String, val text: String, val attachments: List<CopilotAttachment>? = null)

@Serializable
data class CopilotRequest(val messages: List<CopilotMessage>)

@Serializable
data class CopilotResponse(
    val text: String = "",
    /** Older servers send true/false; newer ones a list of what changed. Either way: did anything change? */
    @SerialName("changed") val changedRaw: kotlinx.serialization.json.JsonElement? = null,
) {
    val changed: Boolean get() = when (val c = changedRaw) {
        null, kotlinx.serialization.json.JsonNull -> false
        is kotlinx.serialization.json.JsonArray -> c.isNotEmpty()
        is kotlinx.serialization.json.JsonObject -> c.isNotEmpty()
        is kotlinx.serialization.json.JsonPrimitive -> c.content == "true" || (c.content.toIntOrNull() ?: 0) > 0
    }
}

@Serializable
data class PrefsPatch(
    @SerialName("display_name") val displayName: String? = null,
    val colour: String? = null,
    @SerialName("notify_enabled") val notifyEnabled: Boolean? = null,
    @SerialName("notify_activity") val notifyActivity: Boolean? = null,
    @SerialName("include_either") val includeEither: Boolean? = null,
)

