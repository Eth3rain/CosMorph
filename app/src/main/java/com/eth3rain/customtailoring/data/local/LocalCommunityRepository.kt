package com.eth3rain.customtailoring.data.local

import com.eth3rain.customtailoring.data.mock.DemoCommunity
import com.eth3rain.customtailoring.domain.Comment
import com.eth3rain.customtailoring.domain.CommunityEvent
import com.eth3rain.customtailoring.domain.CommunityQueries
import com.eth3rain.customtailoring.domain.CommunityRepository
import com.eth3rain.customtailoring.domain.CommunityUser
import com.eth3rain.customtailoring.domain.MAX_COMMENT_TEXT
import com.eth3rain.customtailoring.domain.MAX_POST_CONTENT
import com.eth3rain.customtailoring.domain.MAX_POST_IMAGES
import com.eth3rain.customtailoring.domain.MAX_POST_TEXT
import com.eth3rain.customtailoring.domain.MAX_POST_TITLE
import com.eth3rain.customtailoring.domain.MAX_POST_VIDEOS
import com.eth3rain.customtailoring.domain.Post
import com.eth3rain.customtailoring.domain.PostDraft
import com.eth3rain.customtailoring.domain.PostTopics
import com.eth3rain.customtailoring.domain.PostZone
import com.eth3rain.customtailoring.markdown.MediaKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/** 存在文件里的社区数据。 */
@Serializable
data class CommunityData(
    /** 是否已经写入过演示数据。 */
    val seeded: Boolean = false,
    /** 写入的是哪一版演示内容；旧文件没有这个字段，按第一版算。 */
    val seedVersion: Int = 1,
    val users: List<CommunityUser> = emptyList(),
    val posts: List<Post> = emptyList(),
    val comments: List<Comment> = emptyList(),
    /** 本人关注的用户 id。 */
    val following: List<String> = emptyList(),
    val events: List<CommunityEvent> = emptyList(),
)

/**
 * 社区数据的本机实现：全部数据存为应用私有目录下的一个 JSON 文件。
 * 后端接口给出之前，发布、修改、删除、点赞、评论、关注都只发生在本机。
 * 这些写入只有云端账户能做，本地账户只能浏览：[canInteract] 返回否时，写入类的操作什么都不改。
 */
class LocalCommunityRepository(
    private val communityFile: File,
    json: Json,
    /** 删除不再被任何动态、用户或活动引用的图片、视频文件。 */
    private val deleteImage: (String) -> Unit = {},
    /** 演示内容用的配图：返回「图片键 → 文件路径」。取不到的图就不配。 */
    private val demoImages: suspend () -> Map<String, String> = { emptyMap() },
    /** 现在的账户能不能在社区里发帖、关注、点赞、评论。 */
    private val canInteract: suspend () -> Boolean = { true },
) : CommunityRepository {

    private val store = JsonFileStore(communityFile, CommunityData.serializer(), json) { CommunityData() }

    private val mutex = Mutex()

    /** 配图目录扫过一遍了没有（见 [sweepOrphans]）。 */
    private var swept = false

    private val _posts = MutableStateFlow<List<Post>>(emptyList())

    private val _users = MutableStateFlow<Map<String, CommunityUser>>(emptyMap())

    private val _comments = MutableStateFlow<List<Comment>>(emptyList())

    private val _following = MutableStateFlow<Set<String>>(emptySet())

    private val _events = MutableStateFlow<List<CommunityEvent>>(emptyList())

    override val posts: StateFlow<List<Post>> = _posts.asStateFlow()

    override val users: StateFlow<Map<String, CommunityUser>> = _users.asStateFlow()

    override val comments: StateFlow<List<Comment>> = _comments.asStateFlow()

    override val following: StateFlow<Set<String>> = _following.asStateFlow()

    override val events: StateFlow<List<CommunityEvent>> = _events.asStateFlow()

    override suspend fun ensureLoaded() = change { it }

    override suspend fun post(id: String): Post? {
        ensureLoaded()
        return _posts.value.firstOrNull { it.id == id }
    }

    override suspend fun publish(draft: PostDraft): Post? {
        // 本地账户只能浏览社区
        if (!canInteract()) return null
        val post = settle(draft).copy(
            id = UUID.randomUUID().toString(),
            authorId = CommunityUser.ME,
            createdAt = System.currentTimeMillis(),
        )
        change { data -> data.copy(posts = listOf(post) + data.posts) }
        return post
    }

    override suspend fun update(id: String, draft: PostDraft) {
        if (!canInteract()) return
        val next = settle(draft)
        change { data ->
            data.copy(
                // 只能改自己的动态
                posts = data.posts.map { if (it.id == id && isMine(it)) next.copy(id = it.id, authorId = it.authorId, createdAt = it.createdAt) else it },
            )
        }
    }

    /**
     * 把交上来的内容按规矩收一遍：文字、正文和标题的长短，图片和视频的数目（置顶的也算），
     * 置顶的视频和置顶的图只能留一个，没有照片的动态谈不上「用作拍摄示例」。
     */
    private fun settle(draft: PostDraft): Post {
        val rich = draft.content.isNotBlank()
        val text = draft.text.trim().take(if (rich) MAX_POST_CONTENT else MAX_POST_TEXT)
        val video = draft.coverVideo?.takeIf { it.isNotBlank() }
        val covers = draft.covers.filter { it.isNotBlank() }.distinct().takeIf { video == null }.orEmpty().take(MAX_POST_IMAGES)
        // 置顶的图排在正文里的图前面，一起数上限：超出了先少正文里的
        val images = (covers + draft.imagePaths).distinct().take(MAX_POST_IMAGES)
        val videos = (listOfNotNull(video) + draft.videoPaths).distinct().take(MAX_POST_VIDEOS)
        return Post(
            id = "",
            authorId = "",
            createdAt = 0,
            text = text,
            imagePaths = images,
            topics = PostTopics.extract(text),
            allowAsExample = draft.allowAsExample && images.isNotEmpty(),
            title = draft.title.trim().take(MAX_POST_TITLE),
            zone = draft.zone,
            content = if (rich) draft.content.trim().take(MAX_POST_CONTENT) else "",
            cover = video,
            covers = covers,
            videoPaths = videos,
        )
    }

    override suspend fun delete(id: String) {
        if (!canInteract()) return
        // 只能删自己的动态，连同它的评论；配图没有人再引用的话，change() 里的清理会删掉
        change { data ->
            val target = data.posts.firstOrNull { it.id == id && isMine(it) } ?: return@change data
            data.copy(
                posts = data.posts - target,
                comments = data.comments.filterNot { it.postId == id },
            )
        }
    }

    override suspend fun toggleLike(id: String) {
        if (!canInteract()) return
        change { data ->
            data.copy(
                posts = data.posts.map {
                    if (it.id != id) {
                        it
                    } else {
                        // 取消点赞时数量不会减到负数
                        it.copy(liked = !it.liked, likeCount = (it.likeCount + if (it.liked) -1 else 1).coerceAtLeast(0))
                    }
                },
            )
        }
    }

    override suspend fun addComment(postId: String, text: String): Comment? {
        if (!canInteract()) return null
        val clean = text.trim().take(MAX_COMMENT_TEXT)
        if (clean.isEmpty()) return null
        val comment = Comment(
            id = UUID.randomUUID().toString(),
            postId = postId,
            authorId = CommunityUser.ME,
            createdAt = System.currentTimeMillis(),
            text = clean,
        )
        var added: Comment? = null
        change { data ->
            // 动态已经删掉就不能再评论
            if (data.posts.none { it.id == postId }) return@change data
            added = comment
            data.copy(comments = listOf(comment) + data.comments)
        }
        return added
    }

    override suspend fun deleteComment(id: String) {
        if (!canInteract()) return
        change { data -> data.copy(comments = data.comments.filterNot { it.id == id && isMine(it) }) }
    }

    override suspend fun toggleFollow(userId: String): Boolean {
        if (userId == CommunityUser.ME) return false
        // 不能关注时原样返回现在有没有关注
        if (!canInteract()) return userId in _following.value
        var nowFollowing = false
        change { data ->
            val next = if (userId in data.following) data.following - userId else data.following + userId
            nowFollowing = userId in next
            data.copy(
                following = next,
                // 主页上的关注者人数跟着变
                users = data.users.map {
                    if (it.id != userId) it else it.copy(followers = (it.followers + if (nowFollowing) 1 else -1).coerceAtLeast(0))
                },
            )
        }
        return nowFollowing
    }

    override suspend fun examplePosts(): List<Post> {
        ensureLoaded()
        return _posts.value.filter { it.isExample }
    }

    /**
     * 读文件、改数据、写回去，并刷新内存里的列表。
     * 每次都先确认演示数据在不在：没载入过就发布的话，不能让之后的载入把新动态覆盖掉。
     */
    private suspend fun change(transform: suspend (CommunityData) -> CommunityData) = mutex.withLock {
        val stored = store.read()
        // 演示内容更新过：换成新版的，本人发的内容保留
        val outdated = stored.seeded && stored.seedVersion < DemoCommunity.VERSION
        val seeded = when {
            !stored.seeded -> DemoCommunity.seed(demoImages())
            outdated -> DemoCommunity.upgrade(stored, demoImages())
            else -> stored
        }
        // 信息流靠 id 认每一条动态和评论：存档里万一有 id 重复的（旧版本的升级留下过），只留第一份，否则列表会崩
        val cleaned = seeded.copy(
            posts = seeded.posts.distinctBy { it.id },
            comments = seeded.comments.distinctBy { it.id },
        )
        // 演示活动都结束了：按现在的时间重新排一遍，活动列表不会一直空着
        val finished = cleaned.events.isNotEmpty() && cleaned.events.all { it.endAt < System.currentTimeMillis() }
        val current = if (finished) DemoCommunity.rollEvents(cleaned) else cleaned
        val next = transform(current)
        // 和文件里的不一样就写回去（第一次载入、升级、去掉重复的、活动重排都在内）：不写的话每次启动都会重新准备一遍
        // 演示配图、重做升级，重排过的活动时间也会一直往后跳
        if (next != stored) store.write(next)
        // 被换掉的演示配图和头像已经没有人用了
        dropUnusedImages(stored, next)
        // 第一次读进来：配图目录里谁都没引用的文件清掉
        if (!swept) {
            swept = true
            sweepOrphans(next)
        }
        _posts.value = next.posts.sortedByDescending { it.createdAt }
        _users.value = next.users.associateBy { it.id }
        _comments.value = next.comments.sortedByDescending { it.createdAt }
        _following.value = next.following.toSet()
        _events.value = CommunityQueries.upcomingEvents(next.events)
        Unit
    }

    /**
     * 旧数据里有、新数据里没有人引用的图片和视频，交给 [deleteImage]：升级时被换掉的演示配图，
     * 或者本人删掉、改掉的动态里的图和视频（同一张图可能被别的动态引用，只删没人用的）。
     */
    private fun dropUnusedImages(old: CommunityData, next: CommunityData) {
        (picturesOf(old) - picturesOf(next)).forEach(deleteImage)
    }

    /** 这份数据用到的全部图片和视频：动态的（置顶和正文里的）、用户的头像和主页封面、活动的封面和海报。 */
    private fun picturesOf(data: CommunityData): Set<String> = buildSet {
        data.posts.forEach { addAll(it.mediaPaths) }
        data.users.forEach {
            it.avatarPath?.let(::add)
            it.coverPath?.let(::add)
        }
        data.events.forEach {
            it.coverPath?.let(::add)
            it.bannerPath?.let(::add)
            it.bannerFigurePath?.let(::add)
        }
    }

    /**
     * 配图目录里谁都没引用的图片和视频，交给 [deleteImage]：发布页开着的时候应用被杀掉，
     * 刚导进来、还没跟着动态存下的文件就没人认领了。只认图片和视频的扩展名，别的文件（数据文件和它的备份）不动；
     * 刚写出来的文件可能正在导入，也先留着。
     */
    private fun sweepOrphans(data: CommunityData) {
        val used = picturesOf(data)
        val now = System.currentTimeMillis()
        communityFile.parentFile?.listFiles()?.forEach { file ->
            val fresh = now - file.lastModified() < FRESH_FILE_MS
            if (file.isFile && !fresh && file.extension.lowercase() in MEDIA_EXTENSIONS && file.absolutePath !in used) {
                deleteImage(file.absolutePath)
            }
        }
    }

    /** 算得上图片或视频的扩展名。 */
    private val MEDIA_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "mp4", "mov", "m4v", "3gp", "mkv", "webm", "avi", "ts")

    /** 写出来不到这么久（毫秒）的文件不算没人要。 */
    private val FRESH_FILE_MS = 60_000L
}
