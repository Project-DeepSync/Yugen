package org.koitharu.kotatsu.community

import android.net.Uri
import org.koitharu.kotatsu.R
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable
internal fun FollowButton(
	person: JSONObject, enhanced: Boolean = true, modifier: Modifier = Modifier,
	profileAction: Boolean = false, changed: () -> Unit = {},
) {
	val context = LocalContext.current
	val id = person.optLong("id")
	val scope = rememberCoroutineScope()
	var busy by remember { mutableStateOf(false) }
	var followed by remember(person) { mutableStateOf(person.optInt("followed")==1) }
	var confirm by remember { mutableStateOf(false) }
	fun update() {
		busy = true
		scope.launch {
			try {
				context.communityRequest((if(enhanced) "forum/profile/following/" else "me/following/")+id,
					if(followed) "DELETE" else "PUT")
				followed = !followed
				changed()
			} catch (e: CancellationException) { throw e }
			catch (e: Exception) { android.widget.Toast.makeText(context,e.message,0).show() }
			finally { busy=false }
		}
	}
	FilledTonalButton(
		onClick = { if (followed) confirm=true else update() },
		modifier = modifier, enabled = !busy,
		shape = CircleShape,
		colors = if (profileAction && !followed) ButtonDefaults.filledTonalButtonColors(
			containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
		) else ButtonDefaults.filledTonalButtonColors(),
		contentPadding = if (profileAction) PaddingValues(horizontal = 10.dp, vertical = 10.dp) else ButtonDefaults.ContentPadding,
	) {
		if (profileAction) {
			Icon(painterResource(if (followed) R.drawable.ic_check else R.drawable.ic_follow_reader), null, Modifier.size(19.dp))
			Spacer(Modifier.width(6.dp))
		}
		Text(when { followed -> "Following"; person.optInt("followsMe")==1 -> "Follow back"; else -> "Follow" })
	}
	if (confirm) AlertDialog(onDismissRequest={confirm=false},title={Text("Unfollow "+person.str("pseudo")+"?")},
		confirmButton={TextButton({confirm=false; update()}) { Text("Unfollow") }},
		dismissButton={TextButton({confirm=false}) { Text("Cancel") }})
}

@Composable
internal fun MemberActivity(id:Long, me:Long, api:Api, since:String, accent:Color, comments:List<JSONObject>?, open:(JSONObject)->Unit) {
	val context=LocalContext.current
	var filter by androidx.compose.runtime.saveable.rememberSaveable(id,comments!=null) { mutableStateOf("All") }
	var posts by remember { mutableStateOf<List<JSONObject>?>(null) }
	var error by remember { mutableStateOf("") }
	var refresh by remember { mutableIntStateOf(0) }
	LaunchedEffect(refresh,id) {
		error=""
		try {
			posts=context.communityRequest("forum/feed?author=$id&sort=new").rows().filter { it.optLong("user_id")==id }
		} catch(e:CancellationException){throw e}
		catch(e:Exception){error=e.message.orEmpty()}
	}
	val filters = listOfNotNull("All","Posts",if(comments!=null)"Comments" else null,"Reviews")
	val entries = (posts.orEmpty()+comments.orEmpty()).filter {
		when(filter) {
			"Posts" -> it.str("kind") in listOf("post","social")
			"Comments" -> it.has("post_id")
			"Reviews" -> it.str("kind")=="review"
			else -> true
		}
	}.sortedByDescending { it.str("created_at") }
	Column {
		Box(Modifier.padding(horizontal=16.dp)) { ProfileTabs(filters,filter) { filter=it } }
		if(error.isNotBlank()) TextButton({refresh++}){Text("$error · Retry")}
		else if(posts==null) LinearProgressIndicator(Modifier.fillMaxWidth())
		else if(entries.isEmpty()) Text(if (filter == "All") "No recent activity to show." else "No recent "+filter.lowercase()+".",Modifier.padding(18.dp), color=MaterialTheme.colorScheme.onSurfaceVariant)
		entries.forEach { entry -> key(entry) {
			if(entry.has("post_id")) {
				Column(Modifier.fillMaxWidth().clickable {
					api("forum/posts/"+entry.optLong("post_id"),"GET",null) {
						it.rows().firstOrNull()?.let { post -> open(post.put("kind","post")) }
					}
				}.padding(horizontal=18.dp,vertical=14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
					Row(verticalAlignment=Alignment.CenterVertically) {
						Icon(painterResource(R.drawable.ic_novel_comments),null,Modifier.size(18.dp),tint=accent)
						Text("Commented",Modifier.padding(start=8.dp).weight(1f),style=MaterialTheme.typography.titleSmall)
						Text(entry.str("created_at").take(10),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
					}
					Text(entry.str("body").ifBlank { "View attachment" },maxLines=5,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
				}
				HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant.copy(alpha=.4f))
			} else PostCard(entry,me,api,false,{refresh++}){open(entry)}
		} }
		if(since.isNotBlank()) Row(Modifier.padding(horizontal=18.dp,vertical=14.dp),
			verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
			Box(Modifier.size(40.dp).background(accent.copy(alpha=.16f),CircleShape),contentAlignment=Alignment.Center) {
				Icon(painterResource(R.drawable.ic_yugen_logo_header),null,tint=accent,modifier=Modifier.size(22.dp))
			}
			Column {
				Text("Joined Yugen",fontWeight=FontWeight.SemiBold)
				Text(since,color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
			}
		}
	}
}

@Composable
internal fun ReaderRow(person:JSONObject, me:Long, message:Boolean=false) {
	val context=LocalContext.current
	val id=person.optLong("id")
	Row(Modifier.fillMaxWidth().clickable { openProfile(context,id,if(message)"Chat" else "Profile") }
		.padding(vertical=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
		AvatarBadge(person.str("pseudo"),person.str("avatar_url"),44)
		Column(Modifier.weight(1f)) {
			Text(person.str("pseudo"),fontWeight=FontWeight.Bold,maxLines=1)
			val username = person.str("username")
			val detail=when {
				person.optInt("unread")>0 -> "${person.optInt("unread")} unread"
				username.isNotBlank() -> "@$username"
				person.optInt("followsMe")==1 -> "Follows you"
				else -> person.str("bio")
			}
			if(detail.isNotBlank()) Text(detail,maxLines=1,style=MaterialTheme.typography.bodySmall)
		}
		if(!message && id!=me) FollowButton(person)
	}
}

@Composable
internal fun PeoplePage(page:String,id:Long,me:Long,profile:JSONObject?,back:()->Unit) {
	val context=LocalContext.current
	var query by remember { mutableStateOf("") }
	var filter by remember(page) { mutableStateOf(if (page=="Requests") "Requests" else "All") }
	var error by remember { mutableStateOf("") }
	var data by remember { mutableStateOf<JSONObject?>(null) }
	var tick by remember { mutableIntStateOf(0) }
	var busy by remember { mutableStateOf(false) }
	var draft by remember(page,id) { mutableStateOf("") }
	val media = rememberDraftMedia(id, direct = true)
	var actions by remember(id) { mutableStateOf<JSONObject?>(null) }
	var replyTo by remember(id) { mutableStateOf<JSONObject?>(null) }
	var collapsed by remember(id) { mutableStateOf(emptySet<Long>()) }
	var editing by remember(id) { mutableStateOf<JSONObject?>(null) }
	val chat=page=="Chat"
	var search by remember(id) { mutableStateOf(false) }
	var term by remember(id) { mutableStateOf("") }
	var earlier by remember(id) { mutableStateOf(emptyList<JSONObject>()) }
	var more by remember(id) { mutableStateOf(false) }
	var jumpToReply by remember(id) { mutableStateOf(0L) }
	var loadingMore by remember(id) { mutableStateOf(false) }
	val self by produceState<CommunitySession?>(null, chat, me) {
		if (chat) value = CommunityPrefs.loadSession(context)
	}
	val inbox=page=="Messages" || page=="Requests"
	val writing=inbox && filter=="Write"
	val scope=rememberCoroutineScope()
	val list=rememberLazyListState()
	val path=when {
		chat -> "forum/profile/messages/$id"
		inbox && !writing -> "forum/profile/inbox"
		else -> "forum/profile/people?id=$id&type="+page.lowercase()+"&q="+Uri.encode(query)
	}
	editing?.let { message -> EditCommunityText(path, message, { editing = null }) { tick++ } }
	fun change(method:String,payload:JSONObject) {
		if(busy) return
		busy=true
		scope.launch {
			try {
				context.communityRequest(path,method,payload)
				if(method=="POST") {
					draft=""; media.clear(); replyTo=null
					jumpToReply = payload.optLong("parentId")
					collapsed = collapsed - jumpToReply
					term=""
				}
				if(method=="DELETE") {
					earlier=earlier.filterNot { it.optLong("id")==payload.optLong("messageId") }
					if (replyTo?.optLong("id")==payload.optLong("messageId")) replyTo=null
				}
				tick++
			} catch(e:CancellationException){throw e}
			catch(e:Exception){error=e.message.orEmpty()}
			finally{busy=false}
		}
	}
	actions?.let { target ->
		ChatActions(target, target.optLong("sender")==me, {actions=null}, { emoji ->
			replyTo=target
			if (draft.length+emoji.length<=2000) draft+=emoji
			actions=null
		}, {editing=target;actions=null}, {
			actions=null
			change("DELETE",JSONObject().put("messageId",target.getLong("id")))
		})
	}
	LaunchedEffect(path,tick) {
		error=""
		if(!chat) data=null
		if(query.isNotEmpty()) delay(250)
		try {
			val response=context.communityRequest(path)
			data=response
			if(chat) {
				val rows=response.rows()
				if (earlier.isEmpty()) more = rows.size == 60
				if(rows.isNotEmpty()) {
					val jump = jumpToReply
					jumpToReply=0L
					val index = if (jump == 0L) 0 else directRows((earlier + rows).distinctBy { it.optLong("id") }, collapsed)
						.indexOfFirst { it.item.optLong("parent_id")==jump && it.item.optLong("sender")==me }.coerceAtLeast(0)
					list.scrollToItem(index)
					context.communityRequest(path,"PATCH",JSONObject().put("read",rows.last().getLong("id")))
				}
			}
		} catch(e:CancellationException){throw e}
		catch(e:Exception){error=e.message.orEmpty()}
	}
	val c=MaterialTheme.colorScheme
	val name=data?.str("pseudo")?.ifBlank { null } ?: profile?.str("pseudo").orEmpty()
	val avatar=profile?.str("avatar_url").orEmpty().ifBlank { profile?.str("avatarUrl").orEmpty() }
	var menu by remember { mutableStateOf(false) }
	Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding().padding(horizontal=12.dp,vertical=6.dp)) {
		if(chat) Row(Modifier.fillMaxWidth().statusBarsPadding().height(60.dp),verticalAlignment=Alignment.CenterVertically) {
			ProfileIcon(R.drawable.ic_arrow_back,"Back",back)
			Row(Modifier.weight(1f).clickable {openProfile(context,id)},verticalAlignment=Alignment.CenterVertically,
				horizontalArrangement=Arrangement.spacedBy(12.dp)) {
				AvatarBadge(name,avatar,40)
				Text(name,Modifier.weight(1f,fill=false),fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleMedium,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
				Icon(painterResource(R.drawable.ic_chevron_right),null,Modifier.size(16.dp),tint=c.onSurfaceVariant)
			}
			ProfileIcon(R.drawable.ic_search,"Search messages"){search=!search;term=""}
			Box {
				ProfileIcon(R.drawable.ic_more_vert,"Conversation options"){menu=true}
				DropdownMenu(menu,{menu=false},shape=RoundedCornerShape(20.dp)) {
					DropdownMenuItem(text={Text("View profile")},onClick={menu=false;openProfile(context,id)})
					DropdownMenuItem(text={Text("Refresh")},onClick={menu=false;tick++})
					val state=data?.str("state")
					if(state=="accepted" || state=="archived") DropdownMenuItem(
						text={Text(if(state=="accepted")"Archive" else "Restore")},onClick={
							menu=false;change("PATCH",JSONObject().put("state",if(state=="accepted")"archived" else "accepted"))
						})
				}
			}
		} else ProfileBar(if(writing) "New message" else if(inbox)"Messages" else page,{if(writing)filter="All" else back()}) {
			if(inbox && !writing) ProfileIcon(R.drawable.ic_edit,"Write"){filter="Write"}
			ProfileIcon(R.drawable.ic_search,"Search") { if(inbox)filter="Write" else query="" }
		}
		if (chat) HorizontalDivider(color = c.onSurface.copy(alpha = .08f))
		if (chat && search) {
			BackHandler { search=false; term="" }
			TextField(term,{term=it},Modifier.fillMaxWidth(),singleLine=true,placeholder={Text("Search loaded messages")},
				trailingIcon={ProfileIcon(R.drawable.ic_close,"Close search"){search=false;term=""}})
		}
		if(inbox && !writing) ProfileTabs(listOf("All","Unread","Requests","Archived"),filter){filter=it;query=""}
		if(writing) BackHandler { filter="All" }
		if(!chat && (!inbox || writing)) OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),singleLine=true,
			placeholder={Text("Search readers")},shape=RoundedCornerShape(20.dp))
		if(error.isNotBlank()) Text(error,color=MaterialTheme.colorScheme.error)
		else if(data==null) LinearProgressIndicator(Modifier.fillMaxWidth())
		val rows=data?.rows().orEmpty().filter {
			if(!inbox || writing) true else when(filter) {
				"Unread" -> it.str("state")=="accepted" && it.optInt("unread")>0
				"Requests" -> it.str("state")=="request"
				"Archived" -> it.str("state")=="archived"
				else -> it.str("state")=="accepted"
			}
		}
		val thread = remember(rows, earlier) { if (chat) (earlier + rows).distinctBy { it.optLong("id") } else emptyList() }
		val visible = remember(thread,term,collapsed) {
			directRows(thread.filter { it.str("body").contains(term,true) }, collapsed)
		}
		Box(Modifier.weight(1f).fillMaxWidth()) {
		LazyColumn(Modifier.fillMaxSize(),state=list,reverseLayout=chat,contentPadding=PaddingValues(vertical=10.dp)) {
			if (chat) {
				if (visible.isEmpty() && term.isNotBlank()) item { Text("No matches",Modifier.padding(16.dp)) }
				itemsIndexed(visible, key = { _, line -> line.item.getLong("id") }) { index, line ->
					val msg = line.item
					val mid = msg.getLong("id")
					val mine = msg.optLong("sender")==me
					val prior = visible.getOrNull(index+1)?.takeIf { line.depth==it.depth && it.item.optLong("parent_id")==msg.optLong("parent_id") }?.item
					val depth = line.depth.coerceAtMost(4)
					Column(Modifier.fillMaxWidth().drawBehind {
						repeat(depth) {
							val x = (it * 11 + 1).dp.toPx()
							drawLine(c.primary.copy(alpha = .25f), Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
						}
					}.padding(start = (depth * 11).dp)) {
							ChatLine(msg,prior,mine,if(mine) self?.name ?: "You" else name,
								if(mine) self?.avatarUrl.orEmpty() else avatar,line.count,mid in collapsed,
								{collapsed=if(mid in collapsed) collapsed-mid else collapsed+mid}) { if (!busy) actions=msg }
					}
				}
				if (more) item {
					TextButton({
						loadingMore=true
						scope.launch {
							try {
								val batch=context.communityRequest("$path?offset=${thread.size}").rows()
								earlier=batch+earlier
								more=batch.size==60
							} catch (e:CancellationException) { throw e }
							catch (_:Exception) { error="Could not load earlier messages" }
							finally { loadingMore=false }
						}
					},enabled=!loadingMore,modifier=Modifier.fillMaxWidth()) { Text(if(loadingMore)"Loading…" else "Load older messages") }
				} else if (data!=null && term.isBlank()) item {
					Column(Modifier.fillMaxWidth().clickable { openProfile(context,id) }.padding(vertical=18.dp),
						verticalArrangement=Arrangement.spacedBy(6.dp)) {
						AvatarBadge(name,avatar,76)
						Text(name,style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
						profile?.str("bio")?.takeIf { it.isNotBlank() }?.let { Text(it,maxLines=3,color=c.onSurfaceVariant) }
						Text(if (thread.isEmpty()) "Send one message to request a conversation."
							else "Your conversation with $name started here.",style=MaterialTheme.typography.bodyMedium,color=c.onSurfaceVariant)
						Text("View profile",color=c.primary,style=MaterialTheme.typography.labelLarge)
					}
				}
			}
			if(!chat && data!=null && rows.isEmpty()) item {
				Column(Modifier.fillParentMaxWidth().padding(horizontal=24.dp,vertical=54.dp),
					horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)) {
					Icon(painterResource(R.drawable.ic_novel_comments),null,Modifier.size(48.dp),tint=c.onSurfaceVariant)
					Text(if(inbox && !writing)"No messages yet" else "No readers found",
						style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold)
					if(inbox && !writing) {
						Text("Find a reader to talk about your latest chapter or episode.",textAlign=TextAlign.Center,color=c.onSurfaceVariant)
						TextButton({filter="Write"}){Text("Write a message")}
					}
				}
			}
			if (!chat) items(rows) { person -> ReaderRow(person,me,inbox) }
		}
		val showLatest by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
		if (chat && showLatest) SmallFloatingActionButton({scope.launch { list.animateScrollToItem(0) }},
			modifier=Modifier.align(Alignment.BottomEnd).padding(6.dp),shape=CircleShape,containerColor=c.surfaceContainerHigh) {
			Icon(painterResource(R.drawable.ic_expand_more),"Latest message")
		}
		}
		if(chat && data!=null) {
			val state=data?.str("state")
			if(state=="request") {
				Text("Accept this request to reply.",Modifier.padding(12.dp))
				FilledTonalButton({change("PATCH",JSONObject().put("state","accepted"))},Modifier.fillMaxWidth(),enabled=!busy) { Text("Accept request") }
			} else {
				replyTo?.let { parent ->
					Row(Modifier.fillMaxWidth().background(c.primary.copy(alpha=.08f),RoundedCornerShape(18.dp)).padding(start=12.dp),
						verticalAlignment=Alignment.CenterVertically) {
						Column(Modifier.weight(1f)) {
							Text("Replying to " + if(parent.optLong("sender")==me) "yourself" else name, color=c.primary,style=MaterialTheme.typography.labelMedium)
							Text(parent.str("body").substringBeforeLast("![GIF](").ifBlank {"Attachment"},maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
						}
						IconButton({replyTo=null}) {Icon(painterResource(R.drawable.ic_close),"Cancel reply")}
					}
				}
				ChatComposer(draft,{draft=it},media,busy) { message ->
					if (replyTo != null && data?.optBoolean("threadedMessages") != true) error="Refresh this conversation to enable replies."
					else change("POST",JSONObject().put("body",message).putOpt("parentId",replyTo?.optLong("id")))
				}
			}
		}
	}
}
