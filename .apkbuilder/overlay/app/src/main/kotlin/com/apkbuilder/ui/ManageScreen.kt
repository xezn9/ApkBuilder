package com.apkbuilder.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apkbuilder.BuildViewModel
import com.apkbuilder.engine.GhArtifact
import com.apkbuilder.engine.GhRelease
import com.apkbuilder.engine.GhRepoInfo
import com.apkbuilder.engine.GhRunItem
import com.kyant.backdrop.Backdrop
import kotlinx.coroutines.delay

private val SmallPad = PaddingValues(horizontal = 16.dp, vertical = 12.dp)

// ============================================================ صفحة إدارة GitHub

@Composable
fun ManageScreen(vm: BuildViewModel, backdrop: Backdrop, pickAsset: () -> Unit) {
    val m = vm.manage
    val accent = LocalAccent.current
    var section by remember { mutableIntStateOf(0) }
    var pickTarget by remember { mutableStateOf(false) }

    LaunchedEffect(vm.isConnected) {
        if (vm.isConnected) { m.ensureTarget(); m.loadRepos() }
    }
    LaunchedEffect(section, m.targetRepo) {
        when (section) { 1 -> m.loadReleases(); 2 -> m.loadRuns(); else -> Unit }
    }
    // متابعة حيّة: أثناء وجود عملية جارية نحدّث القائمة كل 5 ثوانٍ
    LaunchedEffect(section) {
        while (true) {
            delay(5000)
            if (section == 2 && m.hasActiveRun) m.loadRuns(silent = true)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 20.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("إدارة GitHub", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)

        if (!vm.isConnected) {
            GlassCard(backdrop, Modifier.fillMaxWidth()) {
                Text(
                    "اربط حساب GitHub أولاً من صفحة «البناء» (التوكن) لتتمكن من إدارة المستودعات والإصدارات وعمليات البناء.",
                    color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp, lineHeight = 21.sp
                )
            }
            return@Column
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionChip("المستودعات", section == 0, accent, Modifier.weight(1f)) { section = 0 }
            SectionChip("الإصدارات", section == 1, accent, Modifier.weight(1f)) { section = 1 }
            SectionChip("العمليات", section == 2, accent, Modifier.weight(1f)) { section = 2 }
        }

        m.message?.let { msg ->
            GlassCard(
                backdrop, Modifier.fillMaxWidth().clickable { m.dismissMessage() },
                radius = 24.dp, tint = (if (m.messageOk) Ok else Bad).copy(alpha = 0.16f)
            ) {
                Text(msg, color = Color.White, fontSize = 13.sp, lineHeight = 19.sp)
            }
        }
        m.uploadStatus?.let { Text(it, color = Warn, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }

        if (section != 0) {
            SelectRow("المستودع", m.targetRepo.ifBlank { "اختر مستودعاً" }, true) { pickTarget = true }
            if (m.targetRepo.isBlank()) {
                Text("اختر مستودعاً لعرض إصداراته وعملياته.", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
            }
        }

        when (section) {
            0 -> ReposSection(vm, backdrop)
            1 -> if (m.targetRepo.isNotBlank()) ReleasesSection(vm, backdrop, pickAsset)
            else -> if (m.targetRepo.isNotBlank()) RunsSection(vm, backdrop)
        }
    }

    PickDialog(pickTarget, "اختر المستودع", vm.repos, { it }, { m.setTarget(it); pickTarget = false }) { pickTarget = false }

    if (section == 2) RunDialogs(vm)
}

@Composable
private fun SectionChip(text: String, selected: Boolean, accent: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(IosCard)
            .background(if (selected) accent.copy(alpha = 0.35f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = Color.White, fontSize = 14.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
    }
}

@Composable
private fun SmallAction(text: String, color: Color, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(IosRow)
            .background(color.copy(alpha = if (enabled) 0.22f else 0f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text, color = Color.White.copy(alpha = if (enabled) 1f else 0.4f), fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold, maxLines = 1, textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun ItemBox(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(IosCard)
            .padding(16.dp)
    ) { content() }
}

@Composable
private fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    GlassDialog(
        visible = true, onDismiss = onDismiss, title = title, message = text,
        confirmText = confirm, confirmTint = Bad, onConfirm = { onConfirm(); onDismiss() }
    )
}

// ================================================================ المستودعات

@Composable
private fun ReposSection(vm: BuildViewModel, backdrop: Backdrop) {
    val m = vm.manage
    val accent = LocalAccent.current
    var showCreate by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<GhRepoInfo?>(null) }
    var query by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton(
                backdrop, "مستودع جديد", Icons.Filled.Add, { showCreate = true }, Modifier.weight(1f),
                accent = accent, enabled = !m.busy, radius = 20.dp, contentPadding = SmallPad
            )
            GlassButton(
                backdrop, if (m.reposLoading) "جارٍ التحديث…" else "تحديث", Icons.Filled.Refresh, m::loadRepos, Modifier.weight(1f),
                enabled = !m.reposLoading, radius = 20.dp, contentPadding = SmallPad
            )
        }
        GlassTextField(query, { query = it }, "بحث في المستودعات", Modifier.fillMaxWidth())
        if (vm.settings.lacksScope("delete_repo")) {
            Text(
                "⚠ هذا التوكن بلا صلاحية delete_repo فلن ينجح حذف المستودعات. أنشئ توكناً جديداً من صفحة البناء (افصل الحساب ثم اربطه من جديد).",
                color = Warn, fontSize = 12.5.sp, lineHeight = 19.sp
            )
        }
        val list = m.repos.filter { query.isBlank() || it.fullName.contains(query.trim(), ignoreCase = true) }
        if (list.isEmpty()) {
            Text(if (m.reposLoading) "جارٍ التحميل…" else "لا توجد مستودعات.", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
        }
        list.forEach { r ->
            ItemBox {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.fullName, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text(
                            (if (r.isPrivate) "🔒 خاص" else "🌐 عام") + (if (r.fork) " · fork" else "") + (if (r.archived) " · مؤرشف" else ""),
                            color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp)
                        )
                        if (r.description.isNotBlank()) {
                            Text(r.description, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, maxLines = 2, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                    if (r.fullName == vm.settings.repo) {
                        Text("✓ مختار", color = Ok, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    } else {
                        TextButton(onClick = { vm.selectRepo(r.fullName) }, enabled = !vm.isRunning) { Text("اختيار") }
                    }
                    Icon(
                        Icons.Filled.Delete, "حذف", tint = Bad.copy(alpha = if (m.busy) 0.4f else 1f),
                        modifier = Modifier.size(40.dp).clip(CircleShape).clickable(enabled = !m.busy) { toDelete = r }.padding(9.dp)
                    )
                }
            }
        }
    }

    CreateRepoDialog(showCreate, { showCreate = false }) { n, d, p -> m.createRepo(n, d, p) }
    toDelete?.let { r ->
        DeleteRepoDialog(r, { toDelete = null }) { m.deleteRepo(r.fullName) }
    }
}

@Composable
private fun CreateRepoDialog(visible: Boolean, onDismiss: () -> Unit, onCreate: (String, String, Boolean) -> Unit) {
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var priv by remember { mutableStateOf(true) }
    LaunchedEffect(visible) { if (visible) { name = ""; desc = ""; priv = true } }
    GlassDialog(
        visible = visible, onDismiss = onDismiss, title = "إنشاء مستودع",
        confirmText = "إنشاء", confirmEnabled = name.isNotBlank(),
        onConfirm = { onCreate(name, desc, priv); onDismiss() }
    ) {
        GlassTextField(name, { name = it.replace(' ', '-') }, "اسم المستودع", Modifier.fillMaxWidth())
        GlassTextField(desc, { desc = it }, "الوصف (اختياري)", Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (priv) "خاص 🔒" else "عام 🌐", modifier = Modifier.weight(1f), fontSize = 14.sp)
            IosSwitch(checked = priv, onCheckedChange = { priv = it })
        }
    }
}

@Composable
private fun DeleteRepoDialog(r: GhRepoInfo, onDismiss: () -> Unit, onDelete: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    val short = r.fullName.substringAfter('/')
    val matches = typed.trim() == r.fullName || typed.trim() == short
    GlassDialog(
        visible = true, onDismiss = onDismiss, title = "حذف المستودع نهائياً؟",
        confirmText = "حذف نهائي", confirmTint = Bad, confirmEnabled = matches,
        onConfirm = { onDelete(); onDismiss() }
    ) {
        Text(
            "سيُحذف ${r.fullName} بكل ملفاته وإصداراته وعملياته، ولا يمكن التراجع. اكتب اسمه للتأكيد:",
            fontSize = 14.sp, lineHeight = 21.sp
        )
        GlassTextField(typed, { typed = it }, short, Modifier.fillMaxWidth())
    }
}

// ================================================================== الإصدارات

@Composable
private fun ReleasesSection(vm: BuildViewModel, backdrop: Backdrop, pickAsset: () -> Unit) {
    val m = vm.manage
    val accent = LocalAccent.current
    val uriHandler = LocalUriHandler.current
    var showCreate by remember { mutableStateOf(false) }
    var relToDelete by remember { mutableStateOf<GhRelease?>(null) }
    var assetToDelete by remember { mutableStateOf<Pair<Long, String>?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton(
                backdrop, "إصدار جديد", Icons.Filled.Add, { showCreate = true }, Modifier.weight(1f),
                accent = accent, enabled = !m.busy, radius = 20.dp, contentPadding = SmallPad
            )
            GlassButton(
                backdrop, if (m.releasesLoading) "جارٍ التحديث…" else "تحديث", Icons.Filled.Refresh, m::loadReleases, Modifier.weight(1f),
                enabled = !m.releasesLoading, radius = 20.dp, contentPadding = SmallPad
            )
        }
        if (m.releases.isEmpty()) {
            Text(if (m.releasesLoading) "جارٍ التحميل…" else "لا توجد إصدارات في هذا المستودع.", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
        }
        m.releases.forEach { r ->
            ItemBox {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(r.name.ifBlank { r.tag }, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.weight(1f))
                    if (r.draft) Text("مسودة", color = Warn, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    if (r.prerelease) Text(" · ما قبل الإصدار", color = Warn, fontSize = 12.sp)
                }
                Text("🏷 ${r.tag}", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
                if (r.body.isNotBlank()) {
                    Text(r.body, color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp, maxLines = 3, modifier = Modifier.padding(top = 4.dp))
                }
                r.assets.forEach { a ->
                    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "📎 ${a.name} · ${fmtSize(a.size)} · ⬇${a.downloads}",
                            color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, fontFamily = FontFamily.Monospace,
                            maxLines = 2, modifier = Modifier.weight(1f)
                        )
                        Icon(
                            Icons.Filled.Delete, "حذف الملف", tint = Bad.copy(alpha = if (m.busy) 0.4f else 1f),
                            modifier = Modifier.size(34.dp).clip(CircleShape).clickable(enabled = !m.busy) { assetToDelete = a.id to a.name }.padding(7.dp)
                        )
                    }
                }
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallAction("رفع ملف", accent, !m.busy, Modifier.weight(1f)) { m.beginUpload(r.id); pickAsset() }
                    SmallAction(if (r.draft) "نشر" else "مسودة", Ok, !m.busy, Modifier.weight(1f)) { m.setDraft(r, !r.draft) }
                    SmallAction("فتح", Color.White, r.htmlUrl.isNotBlank(), Modifier.weight(1f)) { uriHandler.openUri(r.htmlUrl) }
                    SmallAction("حذف", Bad, !m.busy, Modifier.weight(1f)) { relToDelete = r }
                }
            }
        }
    }

    CreateReleaseDialog(showCreate, { showCreate = false }) { tag, title, notes, draft, pre -> m.createRelease(tag, title, notes, draft, pre) }
    relToDelete?.let { r ->
        DeleteReleaseDialog(r, { relToDelete = null }) { withTag -> m.deleteRelease(r, withTag) }
    }
    assetToDelete?.let { (id, name) ->
        ConfirmDialog("حذف الملف؟", "سيُحذف $name من الإصدار.", "حذف", { m.deleteAsset(id, name) }) { assetToDelete = null }
    }
}

@Composable
private fun CreateReleaseDialog(visible: Boolean, onDismiss: () -> Unit, onCreate: (String, String, String, Boolean, Boolean) -> Unit) {
    var tag by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var draft by remember { mutableStateOf(false) }
    var pre by remember { mutableStateOf(false) }
    LaunchedEffect(visible) { if (visible) { tag = ""; title = ""; notes = ""; draft = false; pre = false } }
    GlassDialog(
        visible = visible, onDismiss = onDismiss, title = "إصدار جديد",
        confirmText = "إنشاء", confirmEnabled = tag.isNotBlank(),
        onConfirm = { onCreate(tag, title, notes, draft, pre); onDismiss() }
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassTextField(tag, { tag = it.replace(' ', '-') }, "الوسم (مثل v1.0.0)", Modifier.fillMaxWidth())
            GlassTextField(title, { title = it }, "العنوان (اختياري)", Modifier.fillMaxWidth())
            GlassTextField(notes, { notes = it }, "الوصف / ملاحظات الإصدار", Modifier.fillMaxWidth(), singleLine = false)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("حفظه كمسودة (غير منشور)", modifier = Modifier.weight(1f), fontSize = 14.sp)
                IosSwitch(checked = draft, onCheckedChange = { draft = it })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("إصدار ما قبل الإطلاق", modifier = Modifier.weight(1f), fontSize = 14.sp)
                IosSwitch(checked = pre, onCheckedChange = { pre = it })
            }
            Text("إن لم يكن الوسم موجوداً ينشئه GitHub من آخر commit في الفرع الافتراضي. بعد الإنشاء اضغط «رفع ملف» لإرفاق APK.", fontSize = 12.sp, lineHeight = 18.sp, color = Color.White.copy(alpha = 0.7f))
        }
    }
}

@Composable
private fun DeleteReleaseDialog(r: GhRelease, onDismiss: () -> Unit, onDelete: (Boolean) -> Unit) {
    var withTag by remember { mutableStateOf(false) }
    GlassDialog(
        visible = true, onDismiss = onDismiss, title = "حذف الإصدار؟",
        confirmText = "حذف", confirmTint = Bad,
        onConfirm = { onDelete(withTag); onDismiss() }
    ) {
        Text("سيُحذف الإصدار ${r.tag} مع ملفاته المرفقة.", fontSize = 14.sp, lineHeight = 21.sp)
        Row(Modifier.clickable { withTag = !withTag }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = withTag, onCheckedChange = { withTag = it })
            Text("احذف الوسم ${r.tag} أيضاً", fontSize = 14.sp)
        }
    }
}

// ============================================================ عمليات البناء

@Composable
private fun RunsSection(vm: BuildViewModel, backdrop: Backdrop) {
    val m = vm.manage

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        GlassButton(
            backdrop, if (m.runsLoading) "جارٍ التحديث…" else "تحديث", Icons.Filled.Refresh, { m.loadRuns() }, Modifier.fillMaxWidth(),
            enabled = !m.runsLoading, radius = 20.dp, contentPadding = SmallPad
        )
        if (m.runs.isEmpty()) {
            Text(if (m.runsLoading) "جارٍ التحميل…" else "لا توجد عمليات بناء في هذا المستودع.", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
        }
        m.runs.forEach { r ->
            ItemBox(Modifier.clickable { m.openRun(r) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(runIcon(r.status, r.conclusion), fontSize = 18.sp)
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text("${r.name.ifBlank { "تشغيل" }} #${r.number}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text(
                            "${statusLabel(r.status, r.conclusion)} · ${r.branch} · ${r.event} · ${fmtTime(r.createdAt)}",
                            color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, maxLines = 2, modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

/** نافذة تفاصيل التشغيل ونافذة السجل. */
@Composable
private fun RunDialogs(vm: BuildViewModel) {
    val m = vm.manage
    val ctx = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val accent = LocalAccent.current
    var confirmDeleteRun by remember { mutableStateOf<GhRunItem?>(null) }
    var confirmDeleteArt by remember { mutableStateOf<GhArtifact?>(null) }

    m.selectedRun?.let { run ->
        GlassDialog(
            visible = true, onDismiss = m::closeRun,
            title = "${run.name.ifBlank { "تشغيل" }} #${run.number}", dismissText = "إغلاق"
        ) {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        "${runIcon(run.status, run.conclusion)} ${statusLabel(run.status, run.conclusion)} · ${run.branch} · ${fmtTime(run.createdAt)}",
                        fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                    )
                    if (m.detailLoading && m.jobs.isEmpty()) Text("جارٍ تحميل الخطوات…", fontSize = 13.sp)
                    m.jobs.forEach { j ->
                        Text("${runIcon(j.status, j.conclusion)} ${j.name}", fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                        j.steps.forEach { s ->
                            Text("   ${runIcon(s.status, s.conclusion)} ${s.name}", fontSize = 12.5.sp, color = Color.White.copy(alpha = 0.85f))
                        }
                    }
                    if (m.runArtifacts.isNotEmpty()) {
                        Text("الملفات الناتجة", fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                        m.runArtifacts.forEach { a ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "📦 ${a.name} · ${fmtSize(a.sizeBytes)}" + if (a.expired) " · منتهي" else "",
                                    fontSize = 12.5.sp, modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    Icons.Filled.Download, "تنزيل", tint = if (a.expired || m.busy) IosGray else accent,
                                    modifier = Modifier.size(34.dp).clip(CircleShape).clickable(enabled = !m.busy && !a.expired) { m.downloadArtifact(a) }.padding(7.dp)
                                )
                                Icon(
                                    Icons.Filled.Delete, "حذف", tint = Bad,
                                    modifier = Modifier.size(34.dp).clip(CircleShape).clickable(enabled = !m.busy) { confirmDeleteArt = a }.padding(7.dp)
                                )
                            }
                        }
                    }
                    // حالة التنزيل/العملية الجارية تظهر داخل النافذة لأن النافذة تغطي الشاشة
                    m.message?.let { msg ->
                        Text(
                            msg, fontSize = 12.5.sp, lineHeight = 18.sp,
                            color = if (m.messageOk) Ok else Bad,
                            modifier = Modifier
                                .padding(top = 8.dp)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(IosRow)
                                .clickable { m.dismissMessage() }
                                .padding(12.dp)
                        )
                    }
                    if (!run.isActive) {
                        val hasApk = m.runArtifacts.any { !it.expired }
                        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SmallAction(
                                "تنزيل APK", accent, hasApk && !m.busy, Modifier.weight(1f)
                            ) { m.runArtifacts.firstOrNull { !it.expired }?.let { m.downloadArtifact(it) } }
                            SmallAction(
                                "تنزيل المشروع", accent, !m.busy, Modifier.weight(1f)
                            ) { m.downloadProject(run) }
                        }
                    }
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (run.isActive) {
                            SmallAction("إلغاء", Bad, !m.busy, Modifier.weight(1f)) { m.cancelRun(run) }
                        } else {
                            SmallAction("إعادة", Ok, !m.busy, Modifier.weight(1f)) { m.rerun(run, false) }
                            if (run.conclusion == "failure") {
                                SmallAction("الفاشلة", Warn, !m.busy, Modifier.weight(1f)) { m.rerun(run, true) }
                            }
                        }
                        SmallAction("السجل", Color.White, !m.logLoading, Modifier.weight(1f)) { m.showLog(run) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SmallAction("فتح في المتصفح", Color.White, run.htmlUrl.isNotBlank(), Modifier.weight(1f)) { uriHandler.openUri(run.htmlUrl) }
                        SmallAction("حذف", Bad, !m.busy && !run.isActive, Modifier.weight(1f)) { confirmDeleteRun = run }
                    }
                }
        }
    }

    confirmDeleteRun?.let { r ->
        ConfirmDialog("حذف التشغيل؟", "سيُحذف التشغيل #${r.number} وسجله وملفاته الناتجة نهائياً.", "حذف", { m.deleteRun(r) }) { confirmDeleteRun = null }
    }
    confirmDeleteArt?.let { a ->
        ConfirmDialog("حذف الملف الناتج؟", "سيُحذف ${a.name} من هذا التشغيل.", "حذف", { m.deleteArtifact(a) }) { confirmDeleteArt = null }
    }

    m.logText?.let { text ->
        GlassDialog(
            visible = true, onDismiss = m::closeLog, title = m.logTitle ?: "السجل",
            confirmText = "نسخ", dismissText = "إغلاق", onConfirm = { copy(ctx, text) }
        ) {
            Column(Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                Text(text, fontSize = 11.sp, fontFamily = FontFamily.Monospace, lineHeight = 15.sp)
            }
        }
    }
}

// ================================================================== مساعدات

private fun runIcon(status: String, conclusion: String?): String = when (status) {
    "completed" -> when (conclusion) {
        "success" -> "✅"
        "failure", "timed_out", "startup_failure" -> "❌"
        "cancelled" -> "⏹"
        "skipped" -> "⏭"
        else -> "⚪"
    }
    "in_progress", "queued", "waiting", "pending" -> "⏳"
    else -> "⚪"
}

private fun statusLabel(status: String, conclusion: String?): String = when (status) {
    "completed" -> when (conclusion) {
        "success" -> "نجح"
        "failure" -> "فشل"
        "timed_out" -> "انتهت المهلة"
        "cancelled" -> "أُلغي"
        "skipped" -> "تُخطّي"
        else -> "انتهى"
    }
    "in_progress" -> "جارٍ"
    "queued", "waiting", "pending" -> "في الانتظار"
    else -> status
}

private fun fmtTime(iso: String): String = runCatching {
    java.time.ZonedDateTime.parse(iso).withZoneSameInstant(java.time.ZoneId.systemDefault())
        .format(java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm"))
}.getOrDefault(iso)

private fun fmtSize(b: Long): String = when {
    b >= 1_048_576L -> "%.1f MB".format(b / 1_048_576.0)
    b >= 1024L -> "${b / 1024} KB"
    else -> "$b B"
}
