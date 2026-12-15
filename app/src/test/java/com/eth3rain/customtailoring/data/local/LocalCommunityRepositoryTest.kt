package com.eth3rain.customtailoring.data.local

import com.eth3rain.customtailoring.di.AppJson
import com.eth3rain.customtailoring.data.mock.DemoCommunity
import com.eth3rain.customtailoring.domain.Comment
import com.eth3rain.customtailoring.domain.CommunityQueries
import com.eth3rain.customtailoring.domain.CommunityUser
import com.eth3rain.customtailoring.domain.MAX_POST_CONTENT
import com.eth3rain.customtailoring.domain.MAX_POST_IMAGES
import com.eth3rain.customtailoring.domain.MAX_COMMENT_TEXT
import com.eth3rain.customtailoring.domain.MAX_POST_TEXT
import com.eth3rain.customtailoring.domain.MAX_POST_TITLE
import com.eth3rain.customtailoring.domain.MAX_POST_VIDEOS
import com.eth3rain.customtailoring.domain.Post
import com.eth3rain.customtailoring.domain.PostDraft
import com.eth3rain.customtailoring.domain.PostZone
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LocalCommunityRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    /** 被删掉的图片路径。 */
    private val deleted = mutableListOf<String>()

    /** 演示配图：「图片键 → 路径」。只给一部分，其余的演示动态就没有配图。 */
    private var images = mapOf(
        "avatar_ling" to "/img/avatar_ling.jpg",
        "post01_a" to "/img/post01_a.jpg",
        "post03_a" to "/img/post03_a.jpg",
        "event_01" to "/img/event_01.jpg",
    )

    private fun file() = File(folder.root, "community.json")

    @Test
    fun `the first launch seeds a few demo users and posts`() = runTest {
        val repository = repository()

        repository.ensureLoaded()

        assertTrue(repository.posts.value.size >= 8)
        assertTrue(repository.posts.value.first().createdAt >= repository.posts.value.last().createdAt)
        assertTrue(repository.users.value.containsKey("u_ling"))
        // 有一条演示动态带图，并且授权用作拍摄示例
        assertTrue(repository.posts.value.any { "/img/post01_a.jpg" in it.imagePaths })
        assertTrue(repository.examplePosts().isNotEmpty())
        // 演示用户带头像，没给图的用户就没有
        assertEquals("/img/avatar_ling.jpg", repository.users.value.getValue("u_ling").avatarPath)
        assertNull(repository.users.value.getValue("u_mu").avatarPath)
        // 活动只留还没结束的，封面有图才带
        assertTrue(repository.events.value.isNotEmpty())
        assertEquals("/img/event_01.jpg", repository.events.value.first { it.id == "e1" }.coverPath)
        assertTrue(repository.events.value.any { it.coverPath == null })
        // 演示动态带点赞数，评论的时间都晚于对应动态
        assertTrue(repository.posts.value.any { it.likeCount > 0 })
        val comments = repository.comments.value
        assertTrue(comments.size >= 3)
        comments.forEach { comment ->
            val post = repository.post(comment.postId)
            assertNotNull(post)
            assertTrue("评论 ${comment.id} 应晚于动态", comment.createdAt >= post!!.createdAt)
        }
    }

    @Test
    fun `the demo data is written once and not repeated on the next launch`() = runTest {
        repository().ensureLoaded()

        val restarted = repository()
        restarted.ensureLoaded()

        val ids = restarted.posts.value.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.contains("p1"))
    }

    @Test
    fun `publishing puts my post on top with topics parsed from the text`() = runTest {
        val repository = repository()
        repository.ensureLoaded()

        val post = repository.publish(PostDraft("  我的第二件衬衫。#衬衫  ", listOf("/img/mine.jpg"), allowAsExample = true))!!

        assertEquals("我的第二件衬衫。#衬衫", post.text)
        assertEquals(listOf("衬衫"), post.topics)
        assertEquals(CommunityUser.ME, post.authorId)
        assertTrue(repository.isMine(post))
        assertTrue(post.allowAsExample)
        assertEquals(post.id, repository.posts.value.first().id)
    }

    @Test
    fun `publishing trims text and images to the limits`() = runTest {
        val repository = repository()

        val post = repository.publish(
            PostDraft(
                text = "长".repeat(MAX_POST_TEXT + 50),
                imagePaths = (1..MAX_POST_IMAGES + 3).map { "/img/$it.jpg" },
            ),
        )!!

        assertEquals(MAX_POST_TEXT, post.text.length)
        assertEquals(MAX_POST_IMAGES, post.imagePaths.size)
    }

    @Test
    fun `the title is optional and is trimmed and cut to its limit`() = runTest {
        val repository = repository()

        val titled = repository.publish(PostDraft("正文 #衬衫", listOf("/img/mine.jpg"), allowAsExample = true, title = "  第一件衬衫  "))!!
        val blank = repository.publish(PostDraft("没有标题的动态", title = "   "))!!
        val long = repository.publish(PostDraft("标题太长", title = "长".repeat(MAX_POST_TITLE + 5)))!!

        assertEquals("第一件衬衫", titled.title)
        assertEquals("", blank.title)
        assertEquals(MAX_POST_TITLE, long.title.length)
    }

    @Test
    fun `editing takes the whole post from the draft - text title and zone`() = runTest {
        val repository = repository()
        val post = repository.publish(PostDraft("正文", title = "原来的标题", zone = PostZone.GUIDE))!!

        // 修改是把整条动态换成草稿的样子：草稿里没有标题、分区，就都没有了
        repository.update(post.id, PostDraft("只改了正文"))
        assertEquals("只改了正文", repository.post(post.id)?.text)
        assertEquals("", repository.post(post.id)?.title)
        assertNull(repository.post(post.id)?.zone)

        repository.update(post.id, PostDraft("只改了正文", title = " 新的标题 ", zone = PostZone.SHOWCASE))
        assertEquals("新的标题", repository.post(post.id)?.title)
        assertEquals(PostZone.SHOWCASE, repository.post(post.id)?.zone)

        // 别的没动
        assertEquals(post.id, repository.post(post.id)?.id)
        assertEquals(post.createdAt, repository.post(post.id)?.createdAt)
    }

    @Test
    fun `a save from before titles and zones opens with no title and no zone`() = runTest {
        // 加标题和分区之前留下的存档：动态里没有 title 和 zone 这两项
        file().writeText(
            """{"seeded":true,"seedVersion":${DemoCommunity.VERSION},"users":[],"comments":[],"following":[],"events":[], """ +
                """"posts":[{"id":"p1","authorId":"me","createdAt":10,"text":"以前的动态"}]}""",
        )

        val repository = repository()
        repository.ensureLoaded()

        val post = repository.post("p1")
        assertNotNull(post)
        assertEquals("", post!!.title)
        assertNull(post.zone)
        assertEquals("以前的动态", post.text)
    }

    @Test
    fun `publishing and editing store the zone and can clear it`() = runTest {
        val repository = repository()
        val zoned = repository.publish(PostDraft("晒一下做好的裙子", zone = PostZone.SHOWCASE))!!
        val unzoned = repository.publish(PostDraft("没选分区的动态"))!!

        assertEquals(PostZone.SHOWCASE, zoned.zone)
        assertNull(unzoned.zone)

        // 重启之后分区还在
        val restarted = repository()
        restarted.ensureLoaded()
        assertEquals(PostZone.SHOWCASE, restarted.post(zoned.id)?.zone)
        assertNull(restarted.post(unzoned.id)?.zone)

        // 编辑可以改分区，也可以移出所有分区
        restarted.update(zoned.id, PostDraft("改成经验贴", zone = PostZone.GUIDE))
        assertEquals(PostZone.GUIDE, restarted.post(zoned.id)?.zone)

        restarted.update(zoned.id, PostDraft("不放分区里了", zone = null))
        assertNull(restarted.post(zoned.id)?.zone)
    }

    @Test
    fun `consent needs photos`() = runTest {
        val repository = repository()

        val post = repository.publish(PostDraft("没有照片的动态", allowAsExample = true))!!

        assertFalse(post.allowAsExample)
        assertFalse(post.isExample)
    }

    @Test
    fun `editing replaces the text, re-parses topics and can withdraw consent`() = runTest {
        val repository = repository()
        val post = repository.publish(PostDraft("原来说的是衬衫 #衬衫", listOf("/img/mine.jpg"), allowAsExample = true))!!

        // 配图以草稿为准：原样交回去就不变
        repository.update(post.id, PostDraft("后来改成了西装 #西装", post.imagePaths, allowAsExample = false))

        val edited = repository.post(post.id)
        assertEquals("后来改成了西装 #西装", edited?.text)
        assertEquals(listOf("西装"), edited?.topics)
        assertFalse(edited!!.allowAsExample)
        assertEquals(listOf("/img/mine.jpg"), edited.imagePaths)
    }

    @Test
    fun `a post written in Markdown keeps its body cover pictures and videos`() = runTest {
        val repository = repository()
        val body = "## 净胸围怎么量\n\n先量 \$B_0\$，再加放松量 #量体打卡\n\n" +
            ("![](<" + "/img/body.jpg" + ">)") + "\n\n<video src=\"/v/clip.mp4\"/>"

        val post = repository.publish(PostDraft.of(body, covers = listOf("/img/cover.jpg"), title = "教程", zone = PostZone.GUIDE, allowAsExample = true))!!

        assertEquals(body, post.content)
        assertEquals(body, post.body)
        assertEquals(listOf("/img/cover.jpg"), post.covers)
        assertEquals("/img/cover.jpg", post.coverPath)
        assertEquals(listOf("/img/cover.jpg", "/img/body.jpg"), post.imagePaths)
        assertEquals(listOf("/v/clip.mp4"), post.videoPaths)
        assertEquals("净胸围怎么量\n先量 B_0，再加放松量 #量体打卡", post.text)
        assertEquals(listOf("量体打卡"), post.topics)
        assertEquals("教程", post.title)
        assertTrue(post.allowAsExample)

        // 重启之后都在
        val restarted = repository()
        restarted.ensureLoaded()
        assertEquals(post, restarted.post(post.id))

        // 改成只剩文字：置顶图、正文里的图和视频都没有人用了，文件删掉
        restarted.update(post.id, PostDraft.of("只剩文字 #量体打卡"))
        assertEquals("只剩文字 #量体打卡", restarted.post(post.id)?.body)
        assertEquals(setOf("/img/cover.jpg", "/img/body.jpg", "/v/clip.mp4"), deleted.toSet())
    }

    @Test
    fun `a video on top counts as a video not as a picture and limits hold for Markdown posts`() = runTest {
        val repository = repository()

        val topped = repository.publish(PostDraft.of("有视频", coverVideo = "/v/top.mp4", allowAsExample = true))!!
        assertEquals(listOf("/v/top.mp4"), topped.videoPaths)
        assertTrue(topped.imagePaths.isEmpty())
        assertEquals("/v/top.mp4", topped.coverPath)
        // 没有照片谈不上用作拍摄示例
        assertFalse(topped.allowAsExample)

        val long = repository.publish(
            PostDraft(
                text = "长".repeat(MAX_POST_CONTENT + 50),
                content = "文".repeat(MAX_POST_CONTENT + 50),
                coverVideo = "/v/top.mp4",
                videoPaths = (1..MAX_POST_VIDEOS + 2).map { "/v/$it.mp4" },
                imagePaths = (1..MAX_POST_IMAGES + 2).map { "/img/$it.jpg" },
            ),
        )!!
        assertEquals(MAX_POST_CONTENT, long.text.length)
        assertEquals(MAX_POST_CONTENT, long.content.length)
        assertEquals(MAX_POST_VIDEOS, long.videoPaths.size)
        assertEquals("/v/top.mp4", long.videoPaths.first())
        assertEquals(MAX_POST_IMAGES, long.imagePaths.size)
    }

    @Test
    fun `several pinned pictures are kept in order and a pinned video leaves no room for them`() = runTest {
        val repository = repository()
        val pictures = (1..MAX_POST_IMAGES + 2).map { "/img/$it.jpg" }

        // 置顶的图和正文里的图一起数上限：置顶的都留下，正文里的只留到上限
        val post = repository.publish(PostDraft(text = "多张置顶图", content = "多张置顶图", covers = pictures.take(4), imagePaths = pictures.drop(4)))!!
        assertEquals(pictures.take(4), post.covers)
        assertEquals(pictures.take(4), post.coverPictures)
        assertEquals(pictures.take(MAX_POST_IMAGES), post.imagePaths)
        assertEquals(pictures.take(MAX_POST_IMAGES), post.picturePaths)
        assertNull(post.coverVideo)

        // 置顶换成视频：置顶图一张都不留，也没有照片谈不上授权
        val switched = repository.publish(PostDraft(text = "换成视频", content = "换成视频", covers = listOf("/img/a.jpg"), coverVideo = "/v/top.mp4", allowAsExample = true))!!
        assertEquals(emptyList<String>(), switched.covers)
        assertEquals("/v/top.mp4", switched.coverVideo)
        assertEquals("/v/top.mp4", switched.coverPath)
        assertEquals(emptyList<String>(), switched.picturePaths)
        assertFalse(switched.allowAsExample)

        // 重启之后都在
        val restarted = repository()
        restarted.ensureLoaded()
        assertEquals(post, restarted.post(post.id))

        // 修改时去掉两张置顶图：没有人再用的文件删掉，还在用的留着
        restarted.update(post.id, PostDraft(text = "少两张", content = "少两张", covers = pictures.take(2), imagePaths = pictures.drop(4)))
        assertEquals(pictures.take(2), restarted.post(post.id)?.coverPictures)
        assertEquals(setOf("/img/3.jpg", "/img/4.jpg"), deleted.toSet())
    }

    @Test
    fun `a save from when there was only one pinned picture still shows it on top`() = runTest {
        // 加多张置顶图之前存下来的样子：唯一的那张置顶图存在 cover 里，没有 covers
        file().writeText(
            """{"seeded":true,"seedVersion":${DemoCommunity.VERSION},"users":[],"comments":[],"following":[],"events":[], """ +
                """"posts":[{"id":"p1","authorId":"me","createdAt":10,"text":"正文","content":"正文","cover":"/img/top.jpg","imagePaths":["/img/top.jpg","/img/body.jpg"]}]}""",
        )
        val repository = repository()
        repository.ensureLoaded()

        val post = repository.post("p1")!!
        assertEquals(listOf("/img/top.jpg"), post.coverPictures)
        assertEquals("/img/top.jpg", post.coverPath)
        assertEquals(listOf("/img/top.jpg", "/img/body.jpg"), post.picturePaths)
        assertEquals(listOf("/img/top.jpg", "/img/body.jpg"), post.mediaPaths)
    }

    @Test
    fun `a save from before Markdown bodies opens as a post whose body is worked out on the spot`() = runTest {
        file().writeText(
            """{"seeded":true,"seedVersion":${DemoCommunity.VERSION},"users":[],"comments":[],"following":[],"events":[], """ +
                """"posts":[{"id":"p1","authorId":"me","createdAt":10,"text":"以前的动态","imagePaths":["/img/a.jpg","/img/b.jpg"]}]}""",
        )
        val repository = repository()
        repository.ensureLoaded()

        val post = repository.post("p1")!!
        assertEquals("", post.content)
        assertNull(post.cover)
        assertEquals("/img/a.jpg", post.coverPath)
        assertEquals("以前的动态\n\n![](<" + "/img/b.jpg" + ">)", post.body)
    }

    @Test
    fun `someone else's post cannot be edited or deleted`() = runTest {
        val repository = repository()
        repository.ensureLoaded()

        repository.update("p1", PostDraft("改不掉"))
        repository.delete("p1")

        assertEquals(DemoCommunity.seed(emptyMap()).posts.first { it.id == "p1" }.text, repository.post("p1")?.text)
        assertNotNull(repository.post("p1"))
        assertTrue(deleted.isEmpty())
    }

    @Test
    fun `deleting a post removes it and deletes images nobody else uses`() = runTest {
        val repository = repository()
        val shared = repository.publish(PostDraft("共用一张图", listOf("/img/shared.jpg", "/img/only-mine.jpg")))!!
        repository.publish(PostDraft("另一条也用了这张图", listOf("/img/shared.jpg")))

        repository.delete(shared.id)

        assertNull(repository.post(shared.id))
        assertEquals(listOf("/img/only-mine.jpg"), deleted)
        assertEquals(1, repository.posts.value.count { it.authorId == CommunityUser.ME })
    }

    @Test
    fun `everything survives a restart`() = runTest {
        val repository = repository()
        val post = repository.publish(PostDraft("要留着的动态", listOf("/img/mine.jpg"), allowAsExample = true))!!

        val restarted = repository()
        restarted.ensureLoaded()

        assertEquals(post, restarted.post(post.id))
        assertEquals(post.id, restarted.examplePosts().first().id)
    }

    @Test
    fun `a damaged file falls back to a fresh seed instead of crashing`() = runTest {
        file().writeText("{broken")

        val repository = repository()
        repository.ensureLoaded()

        assertTrue(repository.posts.value.isNotEmpty())
    }

    @Test
    fun `without demo images the demo posts simply have no pictures`() = runTest {
        images = emptyMap()

        val repository = repository()
        repository.ensureLoaded()

        assertTrue(repository.posts.value.none { it.authorId != CommunityUser.ME && it.imagePaths.isNotEmpty() })
    }
    @Test
    fun `liking adds one and liking again takes it back`() = runTest {
        val repository = repository()
        repository.ensureLoaded()
        val before = repository.post("p1")!!.likeCount

        repository.toggleLike("p1")

        val liked = repository.post("p1")!!
        assertTrue(liked.liked)
        assertEquals(before + 1, liked.likeCount)

        repository.toggleLike("p1")

        val unliked = repository.post("p1")!!
        assertFalse(unliked.liked)
        assertEquals(before, unliked.likeCount)
    }

    @Test
    fun `the like count never drops below zero`() = runTest {
        val repository = repository()
        val post = repository.publish(PostDraft("没有赞的动态", listOf("/img/mine.jpg")))!!
        // 点赞、取消各一次之后再取消一次，不该出现负数
        repository.toggleLike(post.id)
        repository.toggleLike(post.id)
        assertEquals(0, repository.post(post.id)!!.likeCount)
        assertFalse(repository.post(post.id)!!.liked)
    }

    @Test
    fun `comments land on their post newest first and blank text is refused`() = runTest {
        val repository = repository()
        repository.ensureLoaded()

        val first = repository.addComment("p2", "  腰线好看  ")
        val second = repository.addComment("p2", "侧面照有用")

        assertEquals("腰线好看", first!!.text)
        assertNotNull(second)
        assertEquals(
            listOf(second!!.id, first.id),
            CommunityQueries.commentsOf(repository.comments.value, "p2").map { it.id },
        )
        assertTrue(repository.isMine(first))
        // 空白文字、不存在的动态都不能评论
        assertNull(repository.addComment("p2", "   "))
        assertNull(repository.addComment("no-such-post", "在吗"))
    }

    @Test
    fun `a comment is cut to the length limit`() = runTest {
        val repository = repository()

        val comment = repository.addComment("p3", "长".repeat(MAX_COMMENT_TEXT + 20))!!

        assertEquals(MAX_COMMENT_TEXT, comment.text.length)
    }

    @Test
    fun `only my own comments can be deleted`() = runTest {
        val repository = repository()
        repository.ensureLoaded()
        val mine = repository.addComment("p1", "我的评论")!!
        val theirs = repository.comments.value.first { it.postId == "p1" && it.authorId != CommunityUser.ME }

        repository.deleteComment(theirs.id)
        repository.deleteComment(mine.id)

        assertNotNull(repository.comments.value.firstOrNull { it.id == theirs.id })
        assertNull(repository.comments.value.firstOrNull { it.id == mine.id })
    }

    @Test
    fun `deleting a post takes its comments along`() = runTest {
        val repository = repository()
        val post = repository.publish(PostDraft("带评论的动态"))!!
        repository.addComment(post.id, "第一条")
        repository.addComment("p1", "别处的评论")
        val elsewhere = repository.comments.value.count { it.postId == "p1" }

        repository.delete(post.id)

        // 这条动态的评论没了，别的动态的评论（包括演示数据里的）原样保留
        assertTrue(repository.comments.value.none { it.postId == post.id })
        assertEquals(elsewhere, repository.comments.value.count { it.postId == "p1" })
    }

    @Test
    fun `following toggles and is remembered after a restart`() = runTest {
        val repository = repository()
        repository.ensureLoaded()
        val followersBefore = repository.users.value.getValue("u_mu").followers

        assertTrue(repository.toggleFollow("u_mu"))
        assertTrue("u_mu" in repository.following.value)
        // 主页上的关注者人数跟着变
        assertEquals(followersBefore + 1, repository.users.value.getValue("u_mu").followers)

        val restarted = repository()
        restarted.ensureLoaded()

        assertTrue("u_mu" in restarted.following.value)
        assertEquals(followersBefore + 1, restarted.users.value.getValue("u_mu").followers)

        assertFalse(restarted.toggleFollow("u_mu"))
        assertFalse("u_mu" in restarted.following.value)
        assertEquals(followersBefore, restarted.users.value.getValue("u_mu").followers)
    }

    @Test
    fun `I cannot follow myself`() = runTest {
        val repository = repository()
        repository.ensureLoaded()

        assertFalse(repository.toggleFollow(CommunityUser.ME))

        assertFalse(CommunityUser.ME in repository.following.value)
    }

    @Test
    fun `a local account can only browse`() = runTest {
        var cloud = false
        val repository = LocalCommunityRepository(
            communityFile = file(),
            json = AppJson,
            deleteImage = { deleted.add(it) },
            demoImages = { images },
            canInteract = { cloud },
        )
        repository.ensureLoaded()
        val posts = repository.posts.value
        val users = repository.users.value
        val comments = repository.comments.value

        assertNull(repository.publish(PostDraft("本地账户想发的动态")))
        repository.toggleLike("p1")
        repository.toggleFollow("u_mu")
        assertNull(repository.addComment("p1", "本地账户想发的评论"))
        repository.deleteComment(comments.first().id)
        repository.delete("p1")
        repository.update("p1", PostDraft("改不掉", allowAsExample = true))

        // 什么都没变，也没有图片被删
        assertEquals(posts, repository.posts.value)
        assertEquals(users, repository.users.value)
        assertEquals(comments, repository.comments.value)
        assertTrue(repository.following.value.isEmpty())
        assertTrue(deleted.isEmpty())

        // 登录云端账户之后，同样的操作就生效了
        cloud = true

        assertNotNull(repository.publish(PostDraft("登录后发的动态")))
        repository.toggleLike("p1")
        assertTrue(repository.post("p1")!!.liked)
        assertTrue(repository.toggleFollow("u_mu"))
        assertNotNull(repository.addComment("p1", "登录后发的评论"))

        // 退出登录之后关注关系还在；这时问「关注了没有」如实回答，不会被取消
        cloud = false

        assertTrue(repository.toggleFollow("u_mu"))
        assertTrue("u_mu" in repository.following.value)
    }

    @Test
    fun `data saved before likes comments and following existed still opens`() = runTest {
        // 第 4 个提交写出的文件：没有点赞、评论、关注的字段，也没有关注者人数
        file().writeText(
            """{"seeded":true,"users":[{"id":"u_old","nickname":"老用户","bio":"以前存的"}],""" +
                """"posts":[{"id":"old1","authorId":"u_old","createdAt":10,"text":"旧动态 #旧话题",""" +
                """"imagePaths":[],"topics":["旧话题"],"allowAsExample":false}]}""",
        )

        val repository = repository()
        repository.ensureLoaded()

        val post = repository.post("old1")
        assertNotNull(post)
        assertEquals(0, post!!.likeCount)
        assertFalse(post.liked)
        assertEquals(0, repository.users.value.getValue("u_old").followers)
        assertEquals(emptyList<String>(), repository.following.value.toList())
        // 旧文件里的内容原样保留；演示内容换成了新版，新版里没有挂在旧动态上的评论
        assertTrue(repository.comments.value.none { it.postId == "old1" })
    }

    @Test
    fun `a demo version that is out of date is replaced, my own posts comments and follows stay`() = runTest {
        // 第一版留下的存档：旧的演示数据，加上本人发的一条动态、本人的两条评论、关注的两个用户
        val mine = Post(
            id = "mine1", authorId = CommunityUser.ME, createdAt = 50, text = "我自己的动态 #自制成衣",
            imagePaths = listOf("/img/mine.jpg"),
        )
        val old = CommunityData(
            seeded = true,
            users = listOf(CommunityUser("u_ling", "裁缝阿玲"), CommunityUser("u_gone", "第一版别的用户")),
            posts = listOf(
                Post(id = "p1", authorId = "u_ling", createdAt = 10, text = "旧演示动态 #衬衫", imagePaths = listOf("/img/old_demo.jpg")),
                mine,
            ),
            comments = listOf(
                Comment("old-c", "p1", "u_ling", 12, "旧演示评论"),
                Comment("mine-c", "p1", CommunityUser.ME, 14, "我给旧演示动态的评论"),
                Comment("mine-c2", "mine1", CommunityUser.ME, 15, "给自己的评论"),
            ),
            following = listOf("u_ling", "u_gone"),
        )
        file().writeText(AppJson.encodeToString(CommunityData.serializer(), old))
        var prepared = 0

        val repository = repository(prepared = { prepared++ })
        repository.ensureLoaded()

        // 演示内容是新版，并且写回了文件
        assertEquals(DemoCommunity.VERSION, AppJson.decodeFromString(CommunityData.serializer(), file().readText()).seedVersion)
        assertTrue(repository.posts.value.any { "/img/post01_a.jpg" in it.imagePaths })
        assertTrue(repository.posts.value.none { "/img/old_demo.jpg" in it.imagePaths })
        assertTrue(repository.users.value.getValue("u_ling").nickname != "裁缝阿玲")
        // 本人发的、评论的都保留；挂在已经换掉的旧演示动态上的评论留不住
        assertEquals(mine, repository.post("mine1"))
        assertEquals(listOf("mine-c2"), repository.comments.value.filter { it.authorId == CommunityUser.ME }.map { it.id })
        // 关注的人里，还在的才留：新版演示用户和别的用户都在
        assertEquals(setOf("u_ling", "u_gone"), repository.following.value)
        assertTrue(repository.users.value.containsKey("u_gone"))
        // 旧演示配图被清理，本人的配图不动
        assertEquals(listOf("/img/old_demo.jpg"), deleted)
        assertTrue(repository.events.value.isNotEmpty())

        // 再启动一次：演示内容已经是新版，不再重新准备配图
        val restarted = repository(prepared = { prepared++ })
        restarted.ensureLoaded()
        assertEquals(1, prepared)
        assertEquals(mine, restarted.post("mine1"))
    }

    @Test
    fun `a save from before the posters gets them, and they are not cleaned up as unused`() = runTest {
        // 第二版留下的存档：活动有封面，没有海报
        val second = DemoCommunity.seed(images, 1_800_000_000_000L)
        file().writeText(
            AppJson.encodeToString(
                CommunityData.serializer(),
                second.copy(seedVersion = DemoCommunity.VERSION - 1, events = second.events.map { it.copy(bannerPath = null, bannerFigurePath = null) }),
            ),
        )
        // 这次启动带了海报的图
        images = images + ("banner_e1" to "/img/banner_e1.jpg") + ("figure_e1" to "/img/figure_e1.jpg")

        val repository = repository()
        repository.ensureLoaded()

        val poster = repository.events.value.first { it.id == "e1" }
        assertEquals("/img/banner_e1.jpg", poster.bannerPath)
        assertEquals("/img/figure_e1.jpg", poster.bannerFigurePath)
        assertTrue(deleted.none { it.contains("banner_e1") || it.contains("figure_e1") })
        // 升级之后动态和评论都没有重复的：旧版存档里八位演示用户的动态都在，不能把后加的那几位留下
        val posts = repository.posts.value
        assertEquals(posts.map { it.id }.toSet().size, posts.size)
        val comments = repository.comments.value
        assertEquals(comments.map { it.id }.toSet().size, comments.size)
    }

    @Test
    fun `a save that holds the same post or comment twice is cleaned up on the next launch`() = runTest {
        repository().ensureLoaded()
        // 被旧版本的升级弄重复过的存档：同一条动态、同一条评论各存了两份
        val stored = AppJson.decodeFromString(CommunityData.serializer(), file().readText())
        file().writeText(
            AppJson.encodeToString(
                CommunityData.serializer(),
                stored.copy(posts = stored.posts + stored.posts.take(6), comments = stored.comments + stored.comments.take(3)),
            ),
        )

        val restarted = repository()
        restarted.ensureLoaded()

        // 只留一份，条数和重复之前一样；并且写回了文件
        assertEquals(stored.posts.size, restarted.posts.value.size)
        assertEquals(restarted.posts.value.map { it.id }.toSet().size, restarted.posts.value.size)
        assertEquals(stored.comments.size, restarted.comments.value.size)
        assertEquals(restarted.comments.value.map { it.id }.toSet().size, restarted.comments.value.size)
        val saved = AppJson.decodeFromString(CommunityData.serializer(), file().readText())
        assertEquals(saved.posts.map { it.id }.toSet().size, saved.posts.size)
        assertEquals(saved.comments.map { it.id }.toSet().size, saved.comments.size)
    }

    @Test
    fun `events that have all finished are moved forward on the next launch`() = runTest {
        repository().ensureLoaded()
        // 把存档里的活动都挪到很久以前：装了很久之后，演示活动都过完了
        val stored = AppJson.decodeFromString(CommunityData.serializer(), file().readText())
        val past = System.currentTimeMillis() - 100 * 24 * 3_600_000L
        file().writeText(
            AppJson.encodeToString(
                CommunityData.serializer(),
                stored.copy(events = stored.events.map { it.copy(startAt = past, endAt = past + 1000) }),
            ),
        )

        val restarted = repository()
        restarted.ensureLoaded()

        // 读到过期的活动就按现在的时间重排：还是那几场，封面和海报不变，并且写回了文件
        assertEquals(stored.events.map { it.id }.toSet(), restarted.events.value.map { it.id }.toSet())
        assertEquals(
            stored.events.associate { it.id to it.coverPath },
            restarted.events.value.associate { it.id to it.coverPath },
        )
        assertEquals(
            stored.events.associate { it.id to it.bannerPath },
            restarted.events.value.associate { it.id to it.bannerPath },
        )
        assertTrue(restarted.events.value.all { it.endAt > System.currentTimeMillis() })
        val saved = AppJson.decodeFromString(CommunityData.serializer(), file().readText())
        assertEquals(
            restarted.events.value.associate { it.id to it.startAt },
            saved.events.associate { it.id to it.startAt },
        )
    }

    @Test
    fun `an event that has finished drops off the list while the others stay`() = runTest {
        repository().ensureLoaded()
        val stored = AppJson.decodeFromString(CommunityData.serializer(), file().readText())
        val first = stored.events.minBy { it.startAt }
        val past = System.currentTimeMillis() - 3 * 3_600_000L
        file().writeText(
            AppJson.encodeToString(
                CommunityData.serializer(),
                stored.copy(
                    events = stored.events.map { if (it.id == first.id) it.copy(startAt = past, endAt = past + 1000) else it },
                ),
            ),
        )

        val restarted = repository()
        restarted.ensureLoaded()

        // 列表按开始时间排，所以比的是不比先后的集合
        assertEquals(stored.events.map { it.id }.toSet() - first.id, restarted.events.value.map { it.id }.toSet())
    }

    @Test
    fun `pictures and videos that nothing refers to any more are removed the first time the data loads`() = runTest {
        val folder = file().parentFile!!.apply { mkdirs() }
        val orphan = File(folder, "orphan.jpg").apply { writeText("x") }
        val oldClip = File(folder, "old-clip.mp4").apply { writeText("x") }
        val fresh = File(folder, "fresh.jpg").apply { writeText("x") }
        val keep = File(folder, "keep.jpg").apply { writeText("x") }
        val notes = File(folder, "community.json.bak").apply { writeText("x") }
        // 没人用的两个是早先留下的
        listOf(orphan, oldClip).forEach { it.setLastModified(System.currentTimeMillis() - 10 * 60_000) }

        val repository = LocalCommunityRepository(
            communityFile = file(),
            json = AppJson,
            deleteImage = { deleted.add(it) },
            demoImages = { mapOf("post01_a" to keep.path) },
        )

        repository.ensureLoaded()

        // 删的是没人用的图和视频；动态还在用的、刚写出来的、不是图也不是视频的都不动
        assertEquals(setOf(orphan.path, oldClip.path), deleted.toSet())
        assertTrue(keep.exists() && fresh.exists() && notes.exists())
        // 只扫这一次
        val late = File(folder, "late.png").apply { writeText("x"); setLastModified(System.currentTimeMillis() - 10 * 60_000) }
        repository.ensureLoaded()
        assertEquals(setOf(orphan.path, oldClip.path), deleted.toSet())
        assertTrue(late.exists())
    }

    private fun repository(cloud: Boolean = true, prepared: () -> Unit = {}) = LocalCommunityRepository(
        communityFile = file(),
        json = AppJson,
        deleteImage = { deleted.add(it) },
        demoImages = {
            prepared()
            images
        },
        canInteract = { cloud },
    )
}
