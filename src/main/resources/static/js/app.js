'use strict';

const API = '/api';

const state = {
    apps: [],
    stats: null,
    view: 'table',
    sort: { field: 'appliedDate', dir: 'desc' },
    search: '',
    statusFilter: '',
    gmailConnected: false,
    gmailEmail: null,
    editingId: null,
    selectedIds: new Set()
};

const STATUS = {
    APPLIED:      { label: 'Applied',       color: '#3b82f6', bg: '#eff6ff' },
    PHONE_SCREEN: { label: 'Phone Screen',  color: '#8b5cf6', bg: '#f5f3ff' },
    TECHNICAL:    { label: 'Technical',     color: '#f59e0b', bg: '#fffbeb' },
    ONSITE:       { label: 'On-site',       color: '#f97316', bg: '#fff7ed' },
    OFFER:        { label: 'Offer',         color: '#22c55e', bg: '#f0fdf4' },
    REJECTED:     { label: 'Rejected',      color: '#ef4444', bg: '#fef2f2' },
    GHOSTED:      { label: 'Ghosted',       color: '#94a3b8', bg: '#f8fafc' }
};

// ── API helpers ──────────────────────────────────────────────────────────────

async function req(url, options = {}) {
    const res = await fetch(url, {
        headers: { 'Content-Type': 'application/json' },
        ...options
    });
    if (!res.ok) {
        const txt = await res.text().catch(() => '');
        throw new Error(txt || `HTTP ${res.status}`);
    }
    if (res.status === 204) return null;
    return res.json();
}

const api = {
    getApps:   (s, st) => {
        const p = new URLSearchParams();
        if (s)  p.set('search', s);
        if (st) p.set('status', st);
        return req(`${API}/applications?${p}`);
    },
    createApp: (app)    => req(`${API}/applications`,     { method: 'POST',   body: JSON.stringify(app) }),
    updateApp: (id, app)=> req(`${API}/applications/${id}`,{ method: 'PUT',   body: JSON.stringify(app) }),
    deleteApp: (id)     => req(`${API}/applications/${id}`,{ method: 'DELETE' }),
    bulkDelete: (ids)   => req(`${API}/applications/bulk`, { method: 'DELETE', body: JSON.stringify(ids) }),
    getStats:  ()       => req(`${API}/applications/stats`),
    gmailStatus:   ()   => req(`${API}/gmail/status`),
    gmailSync:     ()   => req(`${API}/gmail/sync`,   { method: 'POST' }),
    gmailDisconnect: () => req(`${API}/gmail/disconnect`, { method: 'DELETE' })
};

// ── Data loading ─────────────────────────────────────────────────────────────

async function loadData() {
    try {
        [state.apps, state.stats] = await Promise.all([
            api.getApps(state.search, state.statusFilter),
            api.getStats()
        ]);
        renderSummaryBar();
        renderCurrentView();
        updateResumeSuggestions();
    } catch (e) {
        showToast('Failed to load: ' + e.message, 'error');
    }
}

async function checkGmailStatus() {
    try {
        const s = await api.gmailStatus();
        state.gmailConnected = s.connected;
        state.gmailEmail = s.email || null;
    } catch (_) {
        state.gmailConnected = false;
        state.gmailEmail = null;
    }
    updateGmailButton();
}

function updateGmailButton() {
    const btn = document.getElementById('gmailBtn');
    const status = document.getElementById('gmailStatus');
    if (state.gmailConnected) {
        btn.textContent = '↻ Sync Gmail';
        btn.onclick = syncGmail;
        const emailLabel = state.gmailEmail ? ` (${state.gmailEmail})` : '';
        status.innerHTML = `<span style="color:#22c55e">● Connected${emailLabel}</span>`
            + ` <button class="switch-account-btn" onclick="switchGmailAccount()" title="Switch account">Switch account</button>`;
    } else {
        btn.textContent = '✉ Connect Gmail';
        btn.onclick = connectGmail;
        status.innerHTML = '';
    }
}

// ── View switching ────────────────────────────────────────────────────────────

function switchView(view) {
    state.view = view;
    document.querySelectorAll('.nav-btn').forEach(b => b.classList.remove('active'));
    document.querySelector(`[data-view="${view}"]`).classList.add('active');
    document.querySelectorAll('.view').forEach(v => v.classList.add('hidden'));
    document.getElementById(view + 'View').classList.remove('hidden');
    renderCurrentView();
}

function renderCurrentView() {
    if (state.view === 'table') renderTable();
    else if (state.view === 'kanban') renderKanban();
    else if (state.view === 'stats') renderStats();
}

// ── Summary bar ───────────────────────────────────────────────────────────────

function renderSummaryBar() {
    if (!state.stats) return;
    const bs = state.stats.byStatus || {};
    const active = (bs.PHONE_SCREEN || 0) + (bs.TECHNICAL || 0) + (bs.ONSITE || 0);
    setEl('totalCount', state.stats.total);
    setEl('activeCount', active);
    setEl('offersCount', bs.OFFER || 0);
    setEl('responseRate', Math.round((state.stats.responseRate || 0) * 100) + '%');
    setEl('followUpCount', (state.stats.needsFollowUp || []).length);
}

// ── TABLE VIEW ────────────────────────────────────────────────────────────────

function renderTable() {
    const apps = getSortedApps();
    const followUpIds = new Set((state.stats?.needsFollowUp || []).map(a => a.id));

    setEl('tableCount', apps.length + ' result' + (apps.length !== 1 ? 's' : ''));
    document.getElementById('tableBody').innerHTML = apps.length
        ? apps.map(app => rowHtml(app, followUpIds.has(app.id))).join('')
        : '<tr><td colspan="7" class="empty-row">No applications yet — add your first one!</td></tr>';

    updateSelectAllCheckbox();
    updateSelectionBar();
}

function rowHtml(app, needsFollowUp) {
    const sc = STATUS[app.status] || STATUS.APPLIED;
    const selected = state.selectedIds.has(app.id);
    const dateStr = app.appliedDate
        ? new Date(app.appliedDate + 'T00:00:00').toLocaleDateString('en-US', { month: 'short', day: 'numeric', year: 'numeric' })
        : '—';

    const companyLink = app.jobUrl
        ? `<a href="${esc(app.jobUrl)}" target="_blank" rel="noopener">${esc(app.company)}</a>`
        : esc(app.company);

    const statusOpts = Object.entries(STATUS).map(([k, v]) =>
        `<option value="${k}" ${app.status === k ? 'selected' : ''}>${v.label}</option>`
    ).join('');

    return `<tr class="${needsFollowUp ? 'needs-followup' : ''} ${selected ? 'row-selected' : ''}">
        <td class="cb-col" onclick="event.stopPropagation()">
            <input type="checkbox" ${selected ? 'checked' : ''} onchange="toggleSelect(${app.id}, this.checked)">
        </td>
        <td class="company-cell">
            ${companyLink}
            ${needsFollowUp ? '<span class="followup-badge" title="No update in 14+ days">⚠</span>' : ''}
        </td>
        <td>${esc(app.role)}</td>
        <td style="white-space:nowrap">${dateStr}</td>
        <td class="resume-cell">${esc(app.resumeVersion || '—')}</td>
        <td>
            <select class="status-select" onchange="quickStatus(${app.id},this)"
                style="--sc:${sc.color}; background:${sc.bg}; color:${sc.color}; border-color:${sc.color}40">
                ${statusOpts}
            </select>
        </td>
        <td class="actions-cell">
            <button class="btn-icon" onclick="openEditModal(${app.id})" title="Edit">✏</button>
            <button class="btn-icon btn-danger" onclick="deleteApp(${app.id})" title="Delete">✕</button>
        </td>
    </tr>`;
}

function getSortedApps() {
    return [...state.apps].sort((a, b) => {
        const { field, dir } = state.sort;
        let av = a[field], bv = b[field];
        if (field === 'appliedDate') {
            av = av ? new Date(av).getTime() : 0;
            bv = bv ? new Date(bv).getTime() : 0;
        } else {
            av = (av || '').toString().toLowerCase();
            bv = (bv || '').toString().toLowerCase();
        }
        const cmp = av < bv ? -1 : av > bv ? 1 : 0;
        return dir === 'asc' ? cmp : -cmp;
    });
}

function sortBy(field) {
    state.sort.dir = state.sort.field === field && state.sort.dir === 'asc' ? 'desc' : 'asc';
    state.sort.field = field;
    document.querySelectorAll('.sort-arrow').forEach(el => el.textContent = '');
    const th = document.querySelector(`[data-sort="${field}"] .sort-arrow`);
    if (th) th.textContent = state.sort.dir === 'asc' ? ' ↑' : ' ↓';
    renderTable();
}

async function quickStatus(id, selectEl) {
    const newStatus = selectEl.value;
    try {
        const app = state.apps.find(a => a.id === id);
        if (!app) return;
        await api.updateApp(id, { ...app, status: newStatus });
        await loadData();
    } catch (e) {
        showToast('Update failed: ' + e.message, 'error');
        selectEl.value = state.apps.find(a => a.id === id)?.status || 'APPLIED';
    }
}

// ── KANBAN ────────────────────────────────────────────────────────────────────

function renderKanban() {
    const board = document.getElementById('kanbanBoard');
    const followUpIds = new Set((state.stats?.needsFollowUp || []).map(a => a.id));
    const COLS = ['APPLIED', 'PHONE_SCREEN', 'TECHNICAL', 'ONSITE', 'OFFER', 'REJECTED', 'GHOSTED'];

    board.innerHTML = COLS.map(status => {
        const sc = STATUS[status];
        const apps = state.apps.filter(a => a.status === status);
        return `<div class="kanban-col" data-status="${status}"
                     ondragover="event.preventDefault();this.classList.add('drag-over')"
                     ondragleave="this.classList.remove('drag-over')"
                     ondrop="kanbanDrop(event,'${status}')">
            <div class="kanban-col-header" style="border-top:3px solid ${sc.color}">
                <span>${sc.label}</span>
                <span class="kanban-count" style="background:${sc.bg};color:${sc.color}">${apps.length}</span>
            </div>
            <div class="kanban-cards">
                ${apps.map(app => kanbanCard(app, followUpIds.has(app.id))).join('')}
            </div>
        </div>`;
    }).join('');
}

function kanbanCard(app, followUp) {
    const dateStr = app.appliedDate
        ? new Date(app.appliedDate + 'T00:00:00').toLocaleDateString('en-US', { month: 'short', day: 'numeric' })
        : '';
    return `<div class="kanban-card ${followUp ? 'needs-followup-card' : ''}"
                 draggable="true"
                 ondragstart="kanbanDragStart(event,${app.id})"
                 ondragend="this.classList.remove('dragging')"
                 onclick="openEditModal(${app.id})">
        ${followUp ? '<div class="card-warning">⚠ Follow up</div>' : ''}
        <div class="card-company">${esc(app.company)}</div>
        <div class="card-role">${esc(app.role)}</div>
        <div class="card-meta">
            ${dateStr ? `<span>📅 ${dateStr}</span>` : ''}
            ${app.resumeVersion ? `<span>📄 ${esc(app.resumeVersion)}</span>` : ''}
        </div>
    </div>`;
}

function kanbanDragStart(e, id) {
    e.dataTransfer.setData('appId', String(id));
    e.target.closest('.kanban-card').classList.add('dragging');
}

async function kanbanDrop(e, newStatus) {
    e.preventDefault();
    e.currentTarget.classList.remove('drag-over');
    const id = parseInt(e.dataTransfer.getData('appId'));
    const app = state.apps.find(a => a.id === id);
    if (!app || app.status === newStatus) return;
    try {
        await api.updateApp(id, { ...app, status: newStatus });
        await loadData();
    } catch (err) {
        showToast('Move failed: ' + err.message, 'error');
    }
}

// ── STATS ─────────────────────────────────────────────────────────────────────

const charts = {};

function renderStats() {
    if (!state.stats) return;
    const bs = state.stats.byStatus || {};
    const active = (bs.PHONE_SCREEN || 0) + (bs.TECHNICAL || 0) + (bs.ONSITE || 0);

    setEl('statTotal', state.stats.total);
    setEl('statActive', active);
    setEl('statOffers', bs.OFFER || 0);
    setEl('statRate', Math.round((state.stats.responseRate || 0) * 100) + '%');

    renderWeeklyChart();
    renderFunnelChart();
    renderResumeTable();
    renderFollowUpList();
}

function renderWeeklyChart() {
    const ctx = document.getElementById('weeklyChart').getContext('2d');
    if (charts.weekly) charts.weekly.destroy();
    const weeks = state.stats.byWeek || [];
    charts.weekly = new Chart(ctx, {
        type: 'line',
        data: {
            labels: weeks.map(w => w.week),
            datasets: [{
                label: 'Applications',
                data: weeks.map(w => w.count),
                borderColor: '#4f46e5',
                backgroundColor: 'rgba(79,70,229,.1)',
                fill: true, tension: 0.3,
                pointRadius: 4, pointBackgroundColor: '#4f46e5'
            }]
        },
        options: {
            responsive: true,
            plugins: { legend: { display: false } },
            scales: { y: { beginAtZero: true, ticks: { stepSize: 1 } } }
        }
    });
}

function renderFunnelChart() {
    const ctx = document.getElementById('funnelChart').getContext('2d');
    if (charts.funnel) charts.funnel.destroy();
    const keys = Object.keys(STATUS);
    const bs = state.stats.byStatus || {};
    charts.funnel = new Chart(ctx, {
        type: 'doughnut',
        data: {
            labels: keys.map(k => STATUS[k].label),
            datasets: [{
                data: keys.map(k => bs[k] || 0),
                backgroundColor: keys.map(k => STATUS[k].color),
                borderWidth: 2, borderColor: '#fff'
            }]
        },
        options: {
            responsive: true,
            plugins: { legend: { position: 'bottom', labels: { padding: 12, font: { size: 11 } } } }
        }
    });
}

function renderResumeTable() {
    const resumes = state.stats.byResume || [];
    document.getElementById('resumeTableBody').innerHTML = resumes.length
        ? resumes.map(r => `<tr>
            <td>${esc(r.version)}</td>
            <td>${r.total}</td>
            <td>${r.responses}</td>
            <td><span class="rate-bar" style="--rate:${Math.round(r.responseRate * 100)}%">${Math.round(r.responseRate * 100)}%</span></td>
        </tr>`).join('')
        : '<tr><td colspan="4" class="empty-row">No resume data yet</td></tr>';
}

function renderFollowUpList() {
    const apps = state.stats.needsFollowUp || [];
    document.getElementById('followUpList').innerHTML = apps.length
        ? apps.map(app => {
            const days = Math.floor((Date.now() - new Date(app.appliedDate + 'T00:00:00').getTime()) / 86400000);
            return `<div class="followup-item" onclick="openEditModal(${app.id})">
                <div><strong>${esc(app.company)}</strong> — ${esc(app.role)}</div>
                <div class="followup-meta">Applied ${days} days ago · ${esc(app.resumeVersion || 'No resume recorded')}</div>
            </div>`;
        }).join('')
        : '<div class="empty-row">All caught up! No follow-ups needed.</div>';
}

// ── MODAL ─────────────────────────────────────────────────────────────────────

function openAddModal() {
    state.editingId = null;
    document.getElementById('modalTitle').textContent = 'Add Application';
    document.getElementById('appForm').reset();
    document.getElementById('appliedDate').value = new Date().toISOString().split('T')[0];
    document.getElementById('saveBtn').textContent = 'Add Application';
    document.getElementById('modal').classList.remove('hidden');
    setTimeout(() => document.getElementById('company').focus(), 50);
}

function openEditModal(id) {
    const app = state.apps.find(a => a.id === id);
    if (!app) return;
    state.editingId = id;
    document.getElementById('modalTitle').textContent = 'Edit Application';
    document.getElementById('company').value    = app.company || '';
    document.getElementById('role').value       = app.role || '';
    document.getElementById('appliedDate').value= app.appliedDate || '';
    document.getElementById('resumeVersion').value = app.resumeVersion || '';
    document.getElementById('statusInput').value= app.status || 'APPLIED';
    document.getElementById('jobUrl').value     = app.jobUrl || '';
    document.getElementById('notes').value      = app.notes || '';
    document.getElementById('saveBtn').textContent = 'Save Changes';
    document.getElementById('modal').classList.remove('hidden');
}

function closeModal() {
    document.getElementById('modal').classList.add('hidden');
    state.editingId = null;
}

async function saveApplication(e) {
    e.preventDefault();
    const app = {
        company:       document.getElementById('company').value.trim(),
        role:          document.getElementById('role').value.trim(),
        appliedDate:   document.getElementById('appliedDate').value || null,
        resumeVersion: document.getElementById('resumeVersion').value.trim() || null,
        status:        document.getElementById('statusInput').value,
        jobUrl:        document.getElementById('jobUrl').value.trim() || null,
        notes:         document.getElementById('notes').value.trim() || null
    };
    const btn = document.getElementById('saveBtn');
    btn.disabled = true;
    try {
        if (state.editingId) {
            await api.updateApp(state.editingId, app);
            showToast('Application updated');
        } else {
            await api.createApp(app);
            showToast('Application added');
        }
        closeModal();
        await loadData();
    } catch (err) {
        showToast('Save failed: ' + err.message, 'error');
    } finally {
        btn.disabled = false;
    }
}

async function deleteApp(id) {
    const app = state.apps.find(a => a.id === id);
    if (!app || !confirm(`Delete "${app.role}" at ${app.company}?`)) return;
    try {
        await api.deleteApp(id);
        showToast('Deleted');
        await loadData();
    } catch (err) {
        showToast('Delete failed: ' + err.message, 'error');
    }
}

// ── MULTI-SELECT ──────────────────────────────────────────────────────────────

function toggleSelect(id, checked) {
    if (checked) state.selectedIds.add(id);
    else state.selectedIds.delete(id);
    updateSelectAllCheckbox();
    updateSelectionBar();
    const row = document.querySelector(`tr[data-id="${id}"]`);
    if (row) row.classList.toggle('row-selected', checked);
}

function toggleSelectAll(cb) {
    const apps = getSortedApps();
    apps.forEach(a => cb.checked ? state.selectedIds.add(a.id) : state.selectedIds.delete(a.id));
    renderTable();
}

function updateSelectAllCheckbox() {
    const cb = document.getElementById('selectAll');
    if (!cb) return;
    const apps = getSortedApps();
    const n = apps.filter(a => state.selectedIds.has(a.id)).length;
    cb.checked = apps.length > 0 && n === apps.length;
    cb.indeterminate = n > 0 && n < apps.length;
}

function updateSelectionBar() {
    const bar = document.getElementById('bulkBar');
    const n = state.selectedIds.size;
    if (n > 0) {
        document.getElementById('bulkCount').textContent = `${n} selected`;
        bar.classList.remove('hidden');
    } else {
        bar.classList.add('hidden');
    }
}

function clearSelection() {
    state.selectedIds.clear();
    renderTable();
}

async function bulkDeleteSelected() {
    const n = state.selectedIds.size;
    if (n === 0) return;
    if (!confirm(`Delete ${n} application${n !== 1 ? 's' : ''}?`)) return;
    try {
        await api.bulkDelete([...state.selectedIds]);
        showToast(`Deleted ${n} application${n !== 1 ? 's' : ''}`);
        state.selectedIds.clear();
        await loadData();
    } catch (err) {
        showToast('Delete failed: ' + err.message, 'error');
    }
}

// ── GMAIL ─────────────────────────────────────────────────────────────────────

function connectGmail() {
    window.location.href = '/api/gmail/auth';
}

async function switchGmailAccount() {
    try {
        await api.gmailDisconnect();
        window.location.href = '/api/gmail/auth';
    } catch (err) {
        showToast('Could not switch account: ' + err.message, 'error');
    }
}

async function syncGmail() {
    const btn = document.getElementById('gmailBtn');
    btn.textContent = '↻ Syncing...';
    btn.disabled = true;
    try {
        const result = await api.gmailSync();
        if (result.imported > 0) {
            showToast(`Imported ${result.imported} new application${result.imported !== 1 ? 's' : ''} from Gmail`);
            await loadData();
        } else {
            showToast('No new applications found in Gmail');
        }
    } catch (err) {
        showToast('Sync failed: ' + err.message, 'error');
    } finally {
        btn.disabled = false;
        updateGmailButton();
    }
}

// ── FILTERS ───────────────────────────────────────────────────────────────────

let filterTimer;
async function applyFilter() {
    clearTimeout(filterTimer);
    filterTimer = setTimeout(async () => {
        state.search = document.getElementById('searchInput').value;
        state.statusFilter = document.getElementById('statusFilter').value;
        state.selectedIds.clear();
        await loadData();
    }, 250);
}

// ── UTILS ─────────────────────────────────────────────────────────────────────

function esc(s) {
    return String(s ?? '').replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;').replace(/"/g,'&quot;');
}

function setEl(id, val) {
    const el = document.getElementById(id);
    if (el) el.textContent = val;
}

function showToast(msg, type = 'success') {
    const toast = document.getElementById('toast');
    toast.textContent = msg;
    toast.className = `toast ${type}`;
    toast.classList.remove('hidden');
    clearTimeout(toast._timer);
    toast._timer = setTimeout(() => toast.classList.add('hidden'), 3500);
}

function updateResumeSuggestions() {
    const versions = [...new Set(state.apps.map(a => a.resumeVersion).filter(Boolean))];
    const dl = document.getElementById('resumeSuggestions');
    if (dl) dl.innerHTML = versions.map(v => `<option value="${esc(v)}">`).join('');
}

// ── INIT ──────────────────────────────────────────────────────────────────────

document.addEventListener('DOMContentLoaded', async () => {
    // Handle Gmail OAuth redirect results
    const params = new URLSearchParams(window.location.search);
    if (params.has('gmail')) {
        const r = params.get('gmail');
        if (r === 'connected')      showToast('Gmail connected successfully!');
        else if (r === 'error')     showToast('Gmail connection failed. Please try again.', 'error');
        else if (r === 'no-credentials') showToast('credentials.json not found. See SETUP.md for instructions.', 'error');
        history.replaceState({}, '', '/');
    }

    await Promise.all([loadData(), checkGmailStatus()]);

    // Keyboard shortcuts
    document.addEventListener('keydown', e => {
        const tag = document.activeElement.tagName;
        if (['INPUT', 'TEXTAREA', 'SELECT'].includes(tag)) return;
        if (e.key === 'n' && !e.ctrlKey && !e.metaKey) openAddModal();
        if (e.key === 'Escape') closeModal();
        if (e.key === '1') switchView('table');
        if (e.key === '2') switchView('kanban');
        if (e.key === '3') switchView('stats');
    });

    // Close modal on backdrop click
    document.getElementById('modal').addEventListener('click', e => {
        if (e.target === e.currentTarget) closeModal();
    });
});
