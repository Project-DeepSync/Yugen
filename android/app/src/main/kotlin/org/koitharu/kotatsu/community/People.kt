package org.koitharu.kotatsu.community

import android.net.Uri
import org.koitharu.kotatsu.R
import androidx.compose.ui.graphics.Color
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
internal fun FollowButton(person: JSONObject, enhanced: Boolean = true, changed: () -> Unit = {}) {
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
	FilledTonalButton({ if (followed) confirm=true else update() },enabled=!busy) {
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
		else if(entries.isEmpty() && filter!="All") Text("No recent "+filter.lowercase()+".",Modifier.padding(18.dp))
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
			val detail=when {
				person.optInt("unread")>0 -> "${person.optInt("unread")} unread"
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
	var filter by remember { mutableStateOf("All") }
	var error by remember { mutableStateOf("") }
	var data by remember { mutableStateOf<JSONObject?>(null) }
	var tick by remember { mutableIntStateOf(0) }
	var busy by remember { mutableStateOf(false) }
	var draft by remember(page,id) { mutableStateOf("") }
	val media = rememberDraftMedia(id, direct = true)
	var editing by remember(id) { mutableStateOf<JSONObject?>(null) }
	val chat=page=="Chat"
	val inbox=page=="Messages"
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
				if(method=="POST") { draft=""; media.clear() }
				tick++
			} catch(e:CancellationException){throw e}
			catch(e:Exception){error=e.message.orEmpty()}
			finally{busy=false}
		}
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
				if(rows.isNotEmpty()) {
					list.scrollToItem(rows.lastIndex)
					context.communityRequest(path,"PATCH",JSONObject().put("read",rows.last().getLong("id")))
				}
			}
		} catch(e:CancellationException){throw e}
		catch(e:Exception){error=e.message.orEmpty()}
	}
	val c=MaterialTheme.colorScheme
	val name=data?.str("pseudo")?.ifBlank { null } ?: profile?.str("pseudo").orEmpty()
	val avatar=profile?.str("avatar_url").orEmpty()
	var menu by remember { mutableStateOf(false) }
	Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding().padding(horizontal=12.dp,vertical=6.dp)) {
		if(chat) Row(Modifier.fillMaxWidth().statusBarsPadding().height(60.dp),verticalAlignment=Alignment.CenterVertically) {
			ProfileIcon(R.drawable.ic_arrow_back,"Back",back)
			Row(Modifier.weight(1f).clickable {openProfile(context,id)},verticalAlignment=Alignment.CenterVertically,
				horizontalArrangement=Arrangement.spacedBy(12.dp)) {
				AvatarBadge(name,avatar,40)
				Text(name,fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleMedium,maxLines=1)
			}
			Box {
				ProfileIcon(R.drawable.ic_more_vert,"Conversation options"){menu=true}
				DropdownMenu(menu,{menu=false}) {
					DropdownMenuItem(text={Text("View profile")},onClick={menu=false;openProfile(context,id)})
					DropdownMenuItem(text={Text("Refresh")},onClick={menu=false;tick++})
					val state=data?.str("state")
					if(state=="accepted" || state=="archived") DropdownMenuItem(
						text={Text(if(state=="accepted")"Archive" else "Restore")},onClick={
							menu=false;change("PATCH",JSONObject().put("state",if(state=="accepted")"archived" else "accepted"))
						})
				}
			}
		} else ProfileBar(if(writing) "New message" else page,{if(writing)filter="All" else back()}) {
			if(inbox && !writing) ProfileIcon(R.drawable.ic_edit,"Write"){filter="Write"}
			ProfileIcon(R.drawable.ic_search,"Search") { if(inbox)filter="Write" else query="" }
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
		LazyColumn(Modifier.weight(1f).fillMaxWidth(),state=list) {
			if(data!=null && rows.isEmpty()) item {
				Column(Modifier.fillParentMaxWidth().padding(horizontal=24.dp,vertical=54.dp),
					horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)) {
					if(chat) AvatarBadge(name,avatar,84) else Icon(painterResource(R.drawable.ic_novel_comments),null,Modifier.size(48.dp),tint=c.onSurfaceVariant)
					Text(if(chat)name else if(inbox && !writing)"No messages yet" else "No readers found",
						style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold)
					if(chat) {
						if(!profile?.str("bio").isNullOrBlank()) Text(profile?.str("bio").orEmpty(),textAlign=TextAlign.Center)
						Text("Send one request to start a conversation. Wait for acceptance before sending more.",
							textAlign=TextAlign.Center,color=c.onSurfaceVariant,style=MaterialTheme.typography.bodyMedium)
						FilledTonalButton({openProfile(context,id)}){Text("View profile")}
					} else if(inbox && !writing) {
						Text("Find a reader to talk about your latest chapter or episode.",textAlign=TextAlign.Center,color=c.onSurfaceVariant)
						TextButton({filter="Write"}){Text("Write a message")}
					}
				}
			}
			items(rows) { person ->
				if(chat) {
					val mine=person.optLong("sender")==me
					Row(Modifier.fillMaxWidth().padding(vertical=4.dp),horizontalArrangement=if(mine)Arrangement.End else Arrangement.Start) {
						Surface(shape=RoundedCornerShape(18.dp),color=if(mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer) {
							Column(Modifier.widthIn(max=280.dp).padding(12.dp)) {
								CommunityText(person.str("body"), color = LocalContentColor.current, direct = true)
								Row(verticalAlignment = Alignment.CenterVertically) {
									Text(ago(person.str("created_at")),style=MaterialTheme.typography.labelSmall)
									if (mine) IconButton({ editing = person }, Modifier.size(36.dp)) {
										Icon(painterResource(R.drawable.ic_edit), "Edit message", Modifier.size(16.dp))
									}
								}
							}
						}
					}
				} else ReaderRow(person,me,inbox)
			}
		}
		if(chat && data!=null) {
			val state=data?.str("state")
			if(state=="request") {
				Text("Accept this request to reply.",Modifier.padding(12.dp))
				FilledTonalButton({change("PATCH",JSONObject().put("state","accepted"))},Modifier.fillMaxWidth(),enabled=!busy) { Text("Accept request") }
			} else {
				Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
					MediaTools(media, commentImages = true, busy = busy) { if (draft.length + it.length <= 2000) draft += it }
				}
				val message = media.body(draft.trim())
				if (message.length > 2000) Text("Shorten your message by ${message.length - 2000} characters.", color = c.error)
				KeyboardMedia(media) {
					Row(Modifier.fillMaxWidth().padding(bottom=8.dp), verticalAlignment=Alignment.CenterVertically,
						horizontalArrangement=Arrangement.spacedBy(8.dp)) {
						TextField(draft, { if (it.length <= 2000) draft = it }, Modifier.weight(1f).then(media.receiver()),
							enabled = !busy, placeholder={Text("Message")}, maxLines=4, shape=RoundedCornerShape(28.dp),
							colors=TextFieldDefaults.colors(focusedIndicatorColor=Color.Transparent,
								unfocusedIndicatorColor=Color.Transparent,focusedContainerColor=c.surfaceContainerHigh,unfocusedContainerColor=c.surfaceContainerHigh))
						FilledIconButton({ change("POST",JSONObject().put("body",message)) },
							enabled=!busy && !media.uploading && message.isNotBlank() && message.length <= 2000,
							modifier=Modifier.size(48.dp)) { Icon(painterResource(R.drawable.ic_arrow_up),"Send") }
					}
				}
			}
		}
	}
}
