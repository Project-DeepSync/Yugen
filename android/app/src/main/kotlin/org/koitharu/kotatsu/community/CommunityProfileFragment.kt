package org.koitharu.kotatsu.community

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.*
import org.koitharu.kotatsu.main.ui.nav.rememberAnyDrawablePainter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import coil3.compose.AsyncImage
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.flowOn
import org.json.JSONObject
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.nav.AppRouter
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.favourites.domain.FavouritesRepository
import org.koitharu.kotatsu.reader.ui.epub.CommunityAccountPage
import org.koitharu.kotatsu.scrobbling.common.domain.Scrobbler
import org.koitharu.kotatsu.scrobbling.common.ui.config.ScrobblerConfigActivity
import org.koitharu.kotatsu.settings.SettingsActivity
import org.koitharu.kotatsu.settings.compose.BaseComposeSettingsFragment
import org.koitharu.kotatsu.settings.compose.DropSauceTheme
import org.koitharu.kotatsu.sync.data.SyncSettings
import org.koitharu.kotatsu.sync.ui.SyncSettingsFragment

internal const val PROFILE_ACTION = "yugen.community.PROFILE"
internal fun openProfile(context: Context, id: Long = 0, page: String = "Profile") {
	context.startActivity(Intent(context, SettingsActivity::class.java).setAction(PROFILE_ACTION)
		.putExtra("member", id).putExtra("page", page))
}

internal suspend fun Context.communityRequest(path: String, method: String = "GET", data: JSONObject? = null) =
	withContext(Dispatchers.IO) {
		val session = CommunityPrefs.loadSession(this@communityRequest)
		val client = CommunityClient(CommunityPrefs.serverUrl(this@communityRequest), session?.token.orEmpty())
		JSONObject(client.request(path, method, data))
	}

internal fun JSONObject.rows(key: String = "items"): List<JSONObject> {
	val data = optJSONArray(key) ?: return emptyList()
	return List(data.length()) { data.getJSONObject(it) }
}

@Composable
internal fun ProfileTabs(options: List<String>, selected: String, select: (String) -> Unit) {
	Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
		options.forEach { label ->
			FilterChip(selected == label, { select(label) }, { Text(label) }, shape = CircleShape)
		}
	}
}

@AndroidEntryPoint
class CommunityProfileFragment : BaseComposeSettingsFragment(R.string.yugen_community_profile) {
	@Inject lateinit var sync: SyncSettings
	@Inject lateinit var trackers: Set<@JvmSuppressWildcards Scrobbler>
	@Inject lateinit var settings: AppSettings
	@Inject lateinit var favourites: FavouritesRepository

	override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?) =
		ComposeView(requireContext()).apply {
			setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
			setContent {
				DropSauceTheme {
					Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface,
						contentColor = MaterialTheme.colorScheme.onSurface) { Profile() }
				}
			}
		}

	@Composable
	private fun Profile() {
		val context = LocalContext.current
		val member = arguments?.getLong("member") ?: 0L
		val entry = arguments?.getString("page") ?: "Profile"
		var page by rememberSaveable { mutableStateOf(entry) }
		var revision by remember { mutableIntStateOf(0) }
		val sessionVersion by CommunityPrefs.sessionChanges.collectAsState()
		var me by remember { mutableLongStateOf(0) }
		var profile by remember { mutableStateOf<JSONObject?>(null) }
		var status by remember { mutableStateOf("") }
		var loading by remember { mutableStateOf(true) }
		var signedOut by remember(sessionVersion, revision) { mutableStateOf(false) }
		var quotes by remember { mutableStateOf(false) }
		var preview by rememberSaveable { mutableStateOf(false) }
		var activePost by remember { mutableStateOf<JSONObject?>(null) }
		val scope = rememberCoroutineScope()
		val own = member == 0L || member == me
		val id = if (member == 0L) me else member
		val mine = own && !preview
		fun back() {
			when {
				activePost != null -> activePost = null
				page != entry -> { page = entry; revision++ }
				!preview -> requireActivity().finish()
				else -> preview = false
			}
		}
		BackHandler(activePost != null || page != entry || preview) { back() }
		LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { revision++ }
		LaunchedEffect(sessionVersion, revision) {
			loading = true
			status = ""
			try {
				val session = CommunityPrefs.loadSession(context)
				signedOut = session == null
				me = if (session != null && CommunityPrefs.isLocalPreview(context)) {
					CommunityPrefs.verify(CommunityPrefs.localTester(context))
				} else session?.let { CommunityPrefs.verify(it) } ?: 0L
				val target = if (member == 0L) me else member
				profile = if (target <= 0) null else try {
					context.communityRequest("forum/profile/members/$target")
				} catch (e: CommunityError) {
					if (e.status !in listOf(401,404)) throw e
					context.communityRequest("members/$target/profile")
				}
			} catch (e: CancellationException) { throw e }
			catch (e: Exception) { status = e.message.orEmpty() }
			loading = false
		}
		val p = profile
		val enhanced = p?.has("options") == true
		if (quotes) QuoteCardGallerySheet { quotes = false }
		val api: Api = { path, method, data, done ->
			scope.launch {
				try { done(context.communityRequest(path,method,data)) }
				catch (e: CancellationException) { throw e }
				catch (e: Exception) { android.widget.Toast.makeText(context,e.message,0).show() }
			}
		}
		activePost?.let {
			Column(Modifier.fillMaxSize().statusBarsPadding()) { Thread(it,me,api,onBack = ::back) }
			return
		}
		when (page) {
			"Admin" -> {
				if (mine && p?.optBoolean("canAdmin") == true) CommunityAdmin(::back)
				else Column { ProfileBar("Admin panel", ::back); Text("Sign in again with the owner GitHub account.") }
				return
			}
			"Notifications" -> {
				Column(Modifier.fillMaxSize()) {
					if (me > 0) Alerts(api,::back,me,null,rememberActiveMediaType(settings)) {activePost=it}
					else {
						ProfileBar("Notifications",::back)
						if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
						else if (signedOut) TextButton({page="Edit"}) { Text("Sign in to Community") }
						else TextButton({revision++}) { Text("Retry") }
					}
				}
				return
			}
			"Edit" -> {
				Column { ProfileBar("Edit profile",::back); CommunityAccountPage(p?.optJSONObject("options")) }
				return
			}
			"Showcase" -> if (p != null) {
				ShowcaseEditor(p,settings,favourites,::back)
				return
			}
			"Readers","Followers","Following","Messages","Requests","Chat" -> {
				PeoplePage(page,id,me,p,::back); return
			}
		}
		val c = MaterialTheme.colorScheme
		var tab by rememberSaveable(preview) { mutableStateOf("Main") }
		val options = p?.optJSONObject("options") ?: JSONObject()
		val featured = options.rows("favorites")
		val accent = c.primary
		val list = rememberLazyListState()
		val pinned by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
		val date = p?.str("created_at").orEmpty().take(7)
		val since = runCatching { java.time.YearMonth.parse(date).format(java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy")) }.getOrDefault(date)
		val accounts = page == "Accounts"
		Box(Modifier.fillMaxSize()) {
		LazyColumn(Modifier.fillMaxSize().navigationBarsPadding(),state=list,
			contentPadding = PaddingValues(bottom=30.dp),
			verticalArrangement = Arrangement.spacedBy(10.dp)) {
			if (accounts || p==null) item { Spacer(Modifier.statusBarsPadding().height(60.dp)) }
			if (loading && p==null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
			if (status.isNotBlank()) item { TextButton({ revision++ }) { Text("$status · Retry") } }
			if (!accounts && p != null) {
				item {
					Box(Modifier.fillMaxWidth()) {
						if(options.str("banner").isNotBlank()) ProfileBanner(options.str("banner"), settings.screenGradientEnabled)
						else if (!own && settings.screenGradientEnabled) {
							Spacer(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(accent.copy(alpha = .16f), Color.Transparent)))
								.statusBarsPadding().height(148.dp))
						}
						Row(Modifier.fillMaxWidth().statusBarsPadding().padding(top=if(options.str("banner").isBlank()) 64.dp else 116.dp,start=18.dp,end=12.dp),
							verticalAlignment=Alignment.Bottom) {
							Box(Modifier.background(c.surface,CircleShape).padding(4.dp)) {
								val avatar=p.str("avatar_url").ifBlank { p.str("avatarUrl") }
								if (avatar.isBlank()) Box(Modifier.size(78.dp).background(accent.copy(alpha=.2f),CircleShape),contentAlignment=Alignment.Center) {
									Text(p.str("pseudo").take(1).uppercase(),color=accent,style=MaterialTheme.typography.displaySmall,fontWeight=FontWeight.Bold)
								} else AvatarBadge(p.str("pseudo"),avatar,78)
							}
						}
					}
				}
				item {
					Column(Modifier.padding(horizontal=20.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
						Row(verticalAlignment=Alignment.CenterVertically) {
							Text(p.str("pseudo"),Modifier.weight(1f,fill=false),style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
							if (p.str("role") == "admin") {
								if (mine) AdminBadge {
									page = if (p.optBoolean("canAdmin")) "Admin" else "Edit"
								} else AdminBadge()
							}
							if (mine) CompositionLocalProvider(LocalContentColor provides accent) {
								ProfileIcon(R.drawable.ic_edit,"Edit profile"){page="Edit"}
							}
						}
						val identity = listOfNotNull(
							p.str("username").takeIf { it.isNotBlank() }?.let { "@$it" },
							p.str("pronouns").takeIf { it.isNotBlank() },
						).joinToString("  ·  ")
						if (identity.isNotBlank()) Text(identity, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
						if (!own && p.optInt("followsMe") == 1) {
							Surface(shape = CircleShape, color = accent.copy(alpha = .12f), contentColor = accent) {
								Text("Follows you", Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
							}
						}
						Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
							horizontalArrangement = Arrangement.spacedBy(18.dp)) {
							for (key in listOf(if (enhanced) "Posts" else "Quotes", "Followers", "Following")) {
								Row(Modifier.clickable(enabled = enhanced && !preview) {
									if (key == "Posts") tab = "Activity" else page = key
								}.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
									Text(p.optInt(key.lowercase(java.util.Locale.ROOT)).toString(), color = accent, fontWeight = FontWeight.Bold)
									Text(" " + key.lowercase(), color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
								}
							}
						}
						if (!own && me > 0) {
							Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
								FollowButton(p, enhanced, Modifier.weight(1f).heightIn(min = 48.dp), profileAction = true) { revision++ }
								if (enhanced && options.optBoolean("messages", true)) {
									FilledTonalIconButton(
										onClick = { openProfile(context, id, "Chat") },
										modifier = Modifier.size(48.dp),
										colors = IconButtonDefaults.filledTonalIconButtonColors(
											containerColor = c.onSurface.copy(alpha = .09f), contentColor = c.onSurface,
										),
									) {
										Icon(painterResource(R.drawable.ic_novel_comments), "Message", Modifier.size(22.dp))
									}
								}
							}
						}
					}
				}
				if (enhanced) {
					val tabs = buildList {
						add("Main"); add("Activity")
						if (mine || options.optBoolean("library")) add("Library")
					}
					item { Box(Modifier.padding(horizontal=16.dp)) { ProfileSections(tabs,tab,accent) { tab=it } } }
				}
				if (tab=="Main" || !enhanced) {
					item {
						Column(Modifier.padding(horizontal=18.dp), verticalArrangement=Arrangement.spacedBy(7.dp)) {
							if (p.str("bio").isNotBlank()) {
								Text("Bio",style=MaterialTheme.typography.titleSmall)
								Text(p.str("bio"), color=c.onSurfaceVariant)
								Spacer(Modifier.height(5.dp))
							}
							if (date.isNotEmpty()) {
								Text("Member since",style=MaterialTheme.typography.titleSmall)
								Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
									Icon(rememberAnyDrawablePainter(R.drawable.ic_yugen_logo_header), null, Modifier.size(18.dp), tint = accent)
									Text(since,color=c.onSurfaceVariant,style=MaterialTheme.typography.bodyMedium)
								}
							}
						}
					}
					if (mine && !enhanced) item { Connections(revision) }
				}
				if(tab=="Main" && (featured.isNotEmpty() || (mine && enhanced))) item {
					Column(Modifier.padding(horizontal=18.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
						Row(verticalAlignment=Alignment.CenterVertically) {
							Text("FEATURED FAVOURITES",Modifier.weight(1f),style=MaterialTheme.typography.labelMedium,color=c.onSurfaceVariant)
							if(mine) ProfileIcon(R.drawable.ic_edit,"Edit showcase"){page="Showcase"}
						}
						if(featured.isNotEmpty()) FeaturedTitles(featured) else Surface(onClick={page="Showcase"},
							color=c.surfaceContainerLow,shape=RoundedCornerShape(18.dp),border=BorderStroke(1.dp,c.outlineVariant.copy(alpha=.55f))) {
							Row(Modifier.fillMaxWidth().padding(16.dp),verticalAlignment=Alignment.CenterVertically,
								horizontalArrangement=Arrangement.spacedBy(14.dp)) {
								Icon(rememberAnyDrawablePainter(R.drawable.ic_add),null,tint=accent)
								Column {
									Text("Feature your favourites",fontWeight=FontWeight.SemiBold)
									Text("Choose up to three titles from any mode.",style=MaterialTheme.typography.bodySmall,color=c.onSurfaceVariant)
								}
							}
						}
					}
				}
			} else if (!accounts && signedOut && !loading && own) item {
				FilledTonalButton({page="Edit"},Modifier.fillMaxWidth().padding(18.dp)) { Text("Sign in to Community") }
			}
			if (!accounts && enhanced && p!=null) {
				when(tab) {
					"Activity" -> item {
						val comments = if (mine || options.optBoolean("comments")) p.rows("comments") else null
						MemberActivity(id,me,api,since,accent,comments) { activePost=it }
					}
					"Main" -> {
						val cards=p.rows("quotes").sortedByDescending { it.optLong("id")==options.optLong("pinned") }
						if(mine) item { TextButton({quotes=true},Modifier.padding(horizontal=12.dp)){Text("My quote cards")} }
						if (mine || cards.isNotEmpty()) item {
							Text("PUBLISHED QUOTE CARDS", Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
								style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
						}
						if (mine && cards.isEmpty()) item {
							Text("No published quotes yet.", Modifier.padding(horizontal = 18.dp),
								style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
						}
						items(cards) { card ->
							Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
								if (card.optLong("id") == options.optLong("pinned")) Text("Pinned", color = accent)
								QuoteCardPreview(quoteDraftFromJson(card))
							}
						}
						if (mine) item { Connections(revision) }
						if(mine || options.optBoolean("stats")) item {
							val stats=p.optJSONObject("stats")
							Text("${stats?.optInt("comments") ?: 0} forum comments   ·   ${stats?.optInt("reviews") ?: 0} reviews",Modifier.padding(horizontal=18.dp),style=MaterialTheme.typography.bodyMedium,color=c.onSurfaceVariant)
						}
					}
					"Library" -> item { Box(Modifier.padding(18.dp)){ProfileLibrary(options.rows("shelf"))} }
				}
			}
			if (mine && accounts) item { Connections(revision, true) }

		}
		val solid = accounts || pinned || p==null
		Box(Modifier.background(if(solid)c.surface else Color.Transparent)) {
			CompositionLocalProvider(LocalContentColor provides if(solid || options.str("banner").isBlank())c.onSurface else Color.White) {
				val atTop = settings.isStatusBarHidden && !accounts && !preview
				val split = atTop && mine && enhanced
				ProfileBar(if(accounts)"Add or manage accounts" else if(preview)"Preview" else if (pinned && !own) p?.str("pseudo").orEmpty() else "",::back,
					atTop = atTop,
					leading = {
						if (split) {
							if (p != null) ProfileIcon(R.drawable.ic_eye,"Preview public profile"){preview=true}
							ProfileIcon(R.drawable.ic_search,"Search readers"){page="Readers"}
						}
					}) {
					if (preview) TextButton({preview=false}) { Text("Exit preview",color=LocalContentColor.current) }
					if (!accounts && mine) {
						if(!split && p!=null) ProfileIcon(R.drawable.ic_eye,"Preview public profile"){preview=true}
						if(enhanced) {
							if(!split) ProfileIcon(R.drawable.ic_search,"Search readers"){page="Readers"}
							ProfileIcon(R.drawable.ic_novel_comments,"Messages"){page="Messages"}
							ProfileIcon(R.drawable.ic_notification,"Notifications"){openProfile(context,page="Notifications")}
						}
						ProfileIcon(R.drawable.ic_account_circle,"Manage connections"){page="Accounts"}
					}
				}
			}
		}
		}

	}
	@Composable
	private fun Connections(revision: Int, setup: Boolean = false) {
		val context = LocalContext.current
		val colors = MaterialTheme.colorScheme
		val services = trackers.sortedBy { it.scrobblerService.id }.filter { setup || it.isEnabled }
		val cloud = sync.isSignedIn && !sync.needsReauth
		if (!setup && services.isEmpty() && !cloud) return
		Column(Modifier.padding(horizontal=18.dp, vertical=6.dp)) {
			Text(if (setup) "Manage connections" else "Connections",style=MaterialTheme.typography.titleSmall)
			Text("Only visible to you",style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
			Spacer(Modifier.height(8.dp))
			Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.surfaceContainerLow)) {
				if (cloud || setup) {
					val provider = sync.provider?.name?.lowercase()?.replaceFirstChar(Char::uppercase)
					val account = when {
						sync.needsReauth -> "Reconnect"
						!cloud -> "Connect"
						sync.isEmailHidden -> provider
						else -> sync.accountName ?: provider
					}
					AccountRow("Cloud sync", account.orEmpty(), R.drawable.ic_cloud_sync) {
						startActivity(Intent(context,SettingsActivity::class.java).setAction(AppRouter.ACTION_SYNC))
					}
				}
				services.forEachIndexed { index, tracker ->
					val service = tracker.scrobblerService
					key(revision,service.id) {
						if(index>0 || cloud || setup) HorizontalDivider(Modifier.padding(start=58.dp),color=colors.outlineVariant.copy(alpha=.4f))
						val user = if(tracker.isEnabled) remember(tracker) { tracker.user.flowOn(Dispatchers.IO) }.collectAsState(null).value else null
						AccountRow(stringResource(service.titleResId),user?.nickname ?: if(tracker.isEnabled) "Connected" else "Connect", service.iconResId) {
							startActivity(Intent(context,ScrobblerConfigActivity::class.java).putExtra(AppRouter.KEY_ID,service.id))
						}
					}
				}
			}
		}
	}
}

@Composable
private fun AccountRow(name:String, detail:String, icon:Int, click:()->Unit) {
	ListItem(headlineContent={Text(detail.ifBlank { name }, maxLines=1)},supportingContent={Text(name)},
		leadingContent={Icon(rememberAnyDrawablePainter(icon),name,Modifier.size(24.dp),tint=Color.Unspecified)},
		trailingContent={Icon(rememberAnyDrawablePainter(R.drawable.ic_chevron_right),null)},
		modifier=Modifier.fillMaxWidth().clickable(onClick=click),
		colors=ListItemDefaults.colors(containerColor=Color.Transparent))
}
