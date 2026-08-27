// Reel Paths — frontend. Vanilla JS, no build step: talks to the Spring Boot
// REST API under /api. Every request has a loading, empty, and error state.

const API = '/api';

// ---------------------------------------------------------------------
// Tabs
// ---------------------------------------------------------------------
document.querySelectorAll('.tab-btn').forEach(btn => {
  btn.addEventListener('click', () => {
    document.querySelectorAll('.tab-btn').forEach(b => {
      b.classList.remove('is-active');
      b.setAttribute('aria-selected', 'false');
    });
    document.querySelectorAll('.tab-panel').forEach(p => p.classList.remove('is-active'));

    btn.classList.add('is-active');
    btn.setAttribute('aria-selected', 'true');
    document.getElementById('tab-' + btn.dataset.tab).classList.add('is-active');

    if (btn.dataset.tab === 'leaderboard') loadLeaderboard();
    if (btn.dataset.tab === 'pathfinder') primeActorDatalists();
  });
});

// ---------------------------------------------------------------------
// Fetch helper — surfaces a "database unreachable" banner on 503s and
// throws for callers to render their own inline error/empty state.
// ---------------------------------------------------------------------
async function api(path) {
  let res;
  try {
    res = await fetch(API + path);
  } catch (networkErr) {
    showDbBanner(true);
    throw new Error('Network error reaching the server.');
  }

  if (res.status === 503) {
    showDbBanner(true);
    const body = await safeJson(res);
    throw new Error(body?.message || 'Database unreachable.');
  }
  showDbBanner(false);

  if (res.status === 404) {
    const body = await safeJson(res);
    throw new NotFoundError(body?.message || 'Not found.');
  }
  if (!res.ok) {
    const body = await safeJson(res);
    throw new Error(body?.message || ('Request failed (' + res.status + ')'));
  }
  return res.json();
}

class NotFoundError extends Error {}

async function safeJson(res) {
  try { return await res.json(); } catch { return null; }
}

function showDbBanner(show) {
  document.getElementById('db-banner').classList.toggle('hidden', !show);
}

// ---------------------------------------------------------------------
// Search tab
// ---------------------------------------------------------------------
const searchInput = document.getElementById('actor-search-input');
const resultsGrid = document.getElementById('search-results');
const actorDetailEl = document.getElementById('actor-detail');
let searchDebounce;

searchInput.addEventListener('input', () => {
  clearTimeout(searchDebounce);
  const q = searchInput.value.trim();
  if (!q) { resultsGrid.innerHTML = ''; return; }
  searchDebounce = setTimeout(() => runSearch(q), 250);
});

async function runSearch(q) {
  resultsGrid.innerHTML = '<p class="state-msg">Searching&hellip;</p>';
  try {
    const actors = await api('/actors/search?q=' + encodeURIComponent(q) + '&limit=12');
    if (actors.length === 0) {
      resultsGrid.innerHTML = `<p class="state-msg">No actors match "${escapeHtml(q)}". Try a different spelling or a shorter name.</p>`;
      return;
    }
    resultsGrid.innerHTML = '';
    actors.forEach(a => resultsGrid.appendChild(actorCard(a)));
  } catch (e) {
    resultsGrid.innerHTML = `<p class="state-msg is-error">${escapeHtml(e.message)}</p>`;
  }
}

function actorCard(actor) {
  const tpl = document.getElementById('tpl-actor-card');
  const node = tpl.content.cloneNode(true);
  const btn = node.querySelector('.actor-card');
  node.querySelector('.actor-card-name').textContent = actor.name;
  node.querySelector('.actor-card-meta').textContent =
    [actor.country, actor.bornYear ? 'b. ' + actor.bornYear : null].filter(Boolean).join(' \u00b7 ');
  btn.addEventListener('click', () => openActor(actor.name));
  return node;
}

async function openActor(name) {
  actorDetailEl.classList.remove('hidden');
  actorDetailEl.innerHTML = '<p class="state-msg">Loading profile&hellip;</p>';
  actorDetailEl.scrollIntoView({ behavior: 'smooth', block: 'nearest' });

  try {
    const actor = await api('/actors/' + encodeURIComponent(name));
    renderActorDetail(actor);
    loadRecommendations(name);
  } catch (e) {
    actorDetailEl.innerHTML = e instanceof NotFoundError
      ? `<p class="state-msg">Couldn't find "${escapeHtml(name)}" in the graph.</p>`
      : `<p class="state-msg is-error">${escapeHtml(e.message)}</p>`;
  }
}

function renderActorDetail(actor) {
  const genrePills = actor.genres.map(g => `<span class="pill">${escapeHtml(g)}</span>`).join('');
  const films = actor.filmography.length
    ? actor.filmography.map(f => `
        <div class="filmography-row">
          <span>${escapeHtml(f.title)}</span>
          <span class="year">${f.year || '\u2014'}</span>
        </div>`).join('')
    : '<p class="state-msg">No credited films yet.</p>';

  actorDetailEl.innerHTML = `
    <div class="actor-detail-head">
      <div>
        <h2 class="actor-detail-name">${escapeHtml(actor.name)}</h2>
        <p class="actor-detail-meta">${escapeHtml(actor.country || 'Unknown origin')}${actor.bornYear ? ' \u00b7 b. ' + actor.bornYear : ''}</p>
      </div>
      <div class="genre-pills">${genrePills}</div>
    </div>
    <h3 class="subhead">Filmography</h3>
    <div class="filmography-list">${films}</div>
    <h3 class="subhead">Might also work well with</h3>
    <div id="rec-grid" class="rec-grid"><p class="state-msg">Looking for genre matches&hellip;</p></div>
  `;
}

async function loadRecommendations(name) {
  const grid = document.getElementById('rec-grid');
  if (!grid) return;
  try {
    const recs = await api('/actors/' + encodeURIComponent(name) + '/recommendations?limit=6');
    if (recs.length === 0) {
      grid.innerHTML = '<p class="state-msg">No genre-matched suggestions yet &mdash; this actor\'s genres are pretty well covered by their existing co-stars.</p>';
      return;
    }
    grid.innerHTML = recs.map(r => `
      <div class="rec-card">
        <div class="rec-card-name">${escapeHtml(r.actorName)}</div>
        <div class="rec-card-reason">${escapeHtml(r.reason)}</div>
      </div>
    `).join('');
  } catch (e) {
    grid.innerHTML = `<p class="state-msg is-error">${escapeHtml(e.message)}</p>`;
  }
}

// ---------------------------------------------------------------------
// Path finder tab
// ---------------------------------------------------------------------
const pathForm = document.getElementById('path-form');
const pathResultEl = document.getElementById('path-result');

pathForm.addEventListener('submit', async (ev) => {
  ev.preventDefault();
  const from = document.getElementById('path-from').value.trim();
  const to = document.getElementById('path-to').value.trim();
  if (!from || !to) return;

  pathResultEl.innerHTML = '<p class="state-msg">Tracing the shortest chain&hellip;</p>';
  try {
    const result = await api('/path?from=' + encodeURIComponent(from) + '&to=' + encodeURIComponent(to));
    renderPath(result);
  } catch (e) {
    pathResultEl.innerHTML = e instanceof NotFoundError
      ? `<p class="state-msg">${escapeHtml(e.message)}</p>`
      : `<p class="state-msg is-error">${escapeHtml(e.message)}</p>`;
  }
});

function renderPath(result) {
  const hopsWord = result.hops === 1 ? 'hop' : 'hops';
  let chain = '<div class="path-chain">';
  result.path.forEach((step, i) => {
    chain += `
      <div class="path-node">
        <span class="path-node-dot"></span>
        <span class="path-node-name">${escapeHtml(step.actorName)}</span>
      </div>`;
    if (step.viaMovie) {
      chain += `
        <div class="path-link">
          <span class="path-link-line"></span>
          <span class="path-link-movie">${escapeHtml(step.viaMovie)}${step.sharedYear ? ' (' + step.sharedYear + ')' : ''}</span>
        </div>`;
    }
  });
  chain += '</div>';

  pathResultEl.innerHTML = `
    <p class="path-summary">${result.hops} ${hopsWord} between ${escapeHtml(result.fromActor)} and ${escapeHtml(result.toActor)}</p>
    ${chain}
  `;
}

async function primeActorDatalists() {
  const fromList = document.getElementById('actor-list-from');
  const toList = document.getElementById('actor-list-to');
  if (fromList.childElementCount > 0) return; // already primed
  try {
    const actors = await api('/actors/search?q=&limit=50');
    const options = actors.map(a => `<option value="${escapeHtml(a.name)}">`).join('');
    fromList.innerHTML = options;
    toList.innerHTML = options;
  } catch {
    // Silent — autocomplete is a nicety; the free-text inputs still work without it.
  }
}

// ---------------------------------------------------------------------
// Leaderboard tab
// ---------------------------------------------------------------------
let leaderboardLoaded = false;

async function loadLeaderboard() {
  if (leaderboardLoaded) return;
  const el = document.getElementById('leaderboard-list');
  el.innerHTML = '<p class="state-msg">Ranking the graph&hellip;</p>';
  try {
    const hubs = await api('/hubs?limit=12');
    if (hubs.length === 0) {
      el.innerHTML = '<p class="state-msg">The graph is empty. Load the seed data first &mdash; see the README.</p>';
      return;
    }
    const max = Math.max(...hubs.map(h => h.collaboratorCount), 1);
    el.innerHTML = hubs.map((h, i) => `
      <div class="hub-row">
        <span class="hub-rank">${i + 1}</span>
        <span class="hub-name" data-name="${escapeHtml(h.name)}">${escapeHtml(h.name)}</span>
        <span class="hub-bar-track"><span class="hub-bar-fill" style="width:${(h.collaboratorCount / max * 100).toFixed(0)}%"></span></span>
        <span class="hub-count">${h.collaboratorCount} co-stars</span>
      </div>
    `).join('');
    el.querySelectorAll('.hub-name').forEach(node => {
      node.addEventListener('click', () => {
        document.querySelector('.tab-btn[data-tab="search"]').click();
        searchInput.value = node.dataset.name;
        openActor(node.dataset.name);
      });
    });
    leaderboardLoaded = true;
  } catch (e) {
    el.innerHTML = `<p class="state-msg is-error">${escapeHtml(e.message)}</p>`;
  }
}

// ---------------------------------------------------------------------
// Startup: check DB health once so the banner is accurate immediately.
// ---------------------------------------------------------------------
(async function checkHealthOnLoad() {
  try {
    const health = await fetch(API + '/health').then(r => r.json());
    showDbBanner(health.status !== 'UP');
  } catch {
    showDbBanner(true);
  }
})();

function escapeHtml(str) {
  return String(str ?? '').replace(/[&<>"']/g, c => ({
    '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
  }[c]));
}
