const outInsert = document.getElementById("out-insert");
const outStats = document.getElementById("out-stats");
const statsCards = document.getElementById("stats-cards");
const listItems = document.getElementById("list-items");

async function fetchJson(url, opts) {
  const r = await fetch(url, opts);
  const data = await r.json().catch(() => ({}));
  if (!r.ok) throw new Error(data.error || r.statusText);
  return data;
}

async function loadStats() {
  const s = await fetchJson("/api/stats");
  statsCards.innerHTML = "";
  const rows = s.perShard ?? s.chunksPerShard ?? [];
  for (const row of rows) {
    const div = document.createElement("div");
    div.className = "card";
    const docs =
      row.documents !== undefined
        ? `<div class="metrics"><span>${row.chunks} chunks</span> · <span>${row.documents} docs</span></div>`
        : `<span>${row.chunks}</span><small>chunks</small>`;
    div.innerHTML = `<strong>${row.shard}</strong>${docs}`;
    statsCards.appendChild(div);
  }
  if (!rows.length) {
    statsCards.innerHTML =
      '<p class="lead">Ainda sem chunks listados — insira documentos ou aguarde o balanceador.</p>';
  }
  outStats.textContent = JSON.stringify(s, null, 2);
}

async function loadItems() {
  const { items } = await fetchJson("/api/items?limit=15");
  listItems.innerHTML = "";
  for (const it of items) {
    const li = document.createElement("li");
    li.textContent = `${it._id} — ${it.label} (${it.note || "—"})`;
    listItems.appendChild(li);
  }
}

document.getElementById("form-one").addEventListener("submit", async (e) => {
  e.preventDefault();
  const fd = new FormData(e.target);
  try {
    const body = {
      label: fd.get("label") || "item",
      note: fd.get("note") || "",
    };
    const r = await fetchJson("/api/items", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
    });
    outInsert.textContent = JSON.stringify(r, null, 2);
    await loadStats();
    await loadItems();
  } catch (err) {
    outInsert.textContent = String(err.message);
  }
});

document.getElementById("btn-bulk").addEventListener("click", async () => {
  const count = parseInt(document.getElementById("bulk-count").value, 10) || 50;
  try {
    const r = await fetchJson("/api/items/bulk", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ count }),
    });
    outInsert.textContent = JSON.stringify(r, null, 2);
    await loadStats();
    await loadItems();
  } catch (err) {
    outInsert.textContent = String(err.message);
  }
});

document.getElementById("btn-refresh").addEventListener("click", async () => {
  try {
    await loadStats();
    await loadItems();
  } catch (err) {
    outStats.textContent = String(err.message);
  }
});

loadStats().catch((e) => {
  outStats.textContent = "Mongo indisponível: " + e.message;
});
loadItems().catch(() => {});
