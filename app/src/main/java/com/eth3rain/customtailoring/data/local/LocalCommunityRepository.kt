package com.eth3rain.customtailoring.data.local

import com.eth3rain.customtailoring.data.mock.DemoCommunity
import com.eth3rain.customtailoring.domain.Comment
import com.eth3rain.customtailoring.domain.CommunityEvent
import com.eth3rain.customtailoring.domain.CommunityQueries
import com.eth3rain.customtailoring.domain.CommunityRepository
import com.eth3rain.customtailoring.domain.CommunityUser
import com.eth3rain.customtailoring.domain.MAX_COMMENT_TEXT
import com.eth3rain.customtailoring.domain.MAX_POST_IMAGES
import com.eth3rain.customtailoring.domain.MAX_POST_TEXT
import com.eth3rain.customtailoring.domain.Post
import com.eth3rain.customtailoring.domain.PostDraft
import com.eth3rain.customtailoring.domain.PostTopics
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
    communityFile: File,
    json: Json,
    /** 删除不再被任何动态、用户或活动引用的图片文件。 */
    private val deleteImage: (String) -> Unit = {},
    /** 演示内容用的配图：返回「图片键 → 文件路径」。取不到的图就不配。 */
    private val demoImages: suspend () -> Map<String, String> = { emptyMap() },
    /** 现在的账户能不能在社区里发帖、关注、点赞、评论。 */
    private val canInteract: suspend () -> Boolean = { true },
) : CommunityRepository {

    private val store = JsonFileStore(communityFile, CommunityData.serializer(), json) { CommunityData() }

    private val mutex = Mutex()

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
        val text = draft.text.trim().take(MAX_POST_TEXT)
        val images = draft.imagePaths.take(MAX_POST_IMAGES)
        val post = Post(
            id = UUID.randomUUID().toString(),
            authorId = CommunityUser.ME,
            createdAt = System.currentTimeMillis(),
            text = text,
            imagePaths = images,
            topics = PostTopics.extract(text),
            // 没有配图的动态谈不上「用作拍摄示例」
            allowAsExample = draft.allowAsExample && images.isNotEmpty(),
        )
        change { data -> data.copy(posts = listOf(post) + data.posts) }
        return post
    }

    override suspend fun update(id: String, text: String, allowAsExample: Boolean) {
        if (!canInteract()) return
        val clean = text.trim().take(MAX_POST_TEXT)
        change { data ->
            data.copy(
                posts = data.posts.map {
                    // 只能改自己的动态；没有配图时授权没有意义
                    if (it.id == id && isMine(it)) {
                        it.copy(
                            text = clean,
                            topics = PostTopics.extract(clean),
                            allowAsExample = allowAsExample && it.imagePaths.isNotEmpty(),
                        )
                    } else {
                        it
                    }
                },
            )
        }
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
        // 演示活动都结束了：按现在的时间重新排一遍，活动列表不会一直空着
        val finished = seeded.events.isNotEmpty() && seeded.events.all { it.endAt < System.currentTimeMillis() }
        val current = if (finished) DemoCommunity.rollEvents(seeded) else seeded
        val next = transform(current)
        // 第一次载入、升级、活动重排都要落盘：否则每次启动都会重新准备一遍演示配图、重做升级，
        // 重排过的活动时间也会一直往后跳
        if (next != current || !stored.seeded || outdated || finished) store.write(next)
        // 被换掉的演示配图和头像已经没有人用了
        dropUnusedImages(stored, next)
        _posts.value = next.posts.sortedByDescending { it.createdAt }
        _users.value = next.users.associateBy { it.id }
        _comments.value = next.comments.sortedByDescending { it.createdAt }
        _following.value = next.following.toSet()
        _events.value = CommunityQueries.upcomingEvents(next.events)
        Unit
    }

    /**
     * 旧数据里有、新数据里没有人引用的图片，交给 [deleteImage]：升级时被换掉的演示配图，
     * 或者本人删掉的动态的配图（同一张图可能被别的动态引用，只删没人用的）。
     */
    private fun dropUnusedImages(old: CommunityData, next: CommunityData) {
        val before = buildSet {
            old.posts.forEach { addAll(it.imagePaths) }
            old.users.forEach {
                it.avatarPath?.let(::add)
                it.coverPath?.let(::add)
            }
            old.events.forEach { it.coverPath?.let(::add) }
        }
        val used = buildSet {
            next.posts.forEach { addAll(it.imagePaths) }
            next.users.forEach {
                it.avatarPath?.let(::add)
                it.coverPath?.let(::add)
            }
            next.events.forEach { it.coverPath?.let(::add) }
        }
        (before - used).forEach(deleteImage)
    }
}
