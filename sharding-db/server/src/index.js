import express from "express";
import path from "path";
import { fileURLToPath } from "url";
import { MongoClient, ObjectId } from "mongodb";

const __dirname = path.dirname(fileURLToPath(import.meta.url));

const MONGODB_URI = process.env.MONGODB_URI ?? "mongodb://127.0.0.1:27017";
const DB_NAME = process.env.DB_NAME ?? "shardDemo";
const COLLECTION = process.env.COLLECTION_NAME ?? "items";
const NS = `${DB_NAME}.${COLLECTION}`;

const client = new MongoClient(MONGODB_URI);

async function getCollection() {
  await client.connect();
  return client.db(DB_NAME).collection(COLLECTION);
}

const app = express();
app.use(express.json());
app.use(express.static(path.join(__dirname, "..", "public")));

app.get("/api/health", async (_req, res) => {
  try {
    await client.connect();
    await client.db("admin").command({ ping: 1 });
    res.json({ ok: true, mongos: MONGODB_URI });
  } catch (e) {
    res.status(503).json({ ok: false, error: String(e.message) });
  }
});

/** Insere um documento; _id é ObjectId — o cluster distribui por hash de _id */
app.post("/api/items", async (req, res) => {
  try {
    const col = await getCollection();
    const { label, note } = req.body ?? {};
    const doc = {
      label: typeof label === "string" ? label : "item",
      note: typeof note === "string" ? note : "",
      createdAt: new Date(),
    };
    const r = await col.insertOne(doc);
    res.status(201).json({
      insertedId: r.insertedId.toHexString(),
      shardKey: { _id: "hashed" },
      hint: "O chunk é escolhido pelo hash do ObjectId — veja a distribuição em /api/stats",
    });
  } catch (e) {
    res.status(500).json({ error: String(e.message) });
  }
});

/** Lote para enxergar distribuição entre shards mais rápido */
app.post("/api/items/bulk", async (req, res) => {
  try {
    const n = Math.min(500, Math.max(1, parseInt(req.body?.count ?? "50", 10) || 50));
    const col = await getCollection();
    const docs = Array.from({ length: n }, (_, i) => ({
      label: `bulk-${i}`,
      note: `batch at ${new Date().toISOString()}`,
      createdAt: new Date(),
    }));
    const r = await col.insertMany(docs);
    res.status(201).json({ inserted: Object.keys(r.insertedIds).length });
  } catch (e) {
    res.status(500).json({ error: String(e.message) });
  }
});

app.get("/api/items", async (req, res) => {
  try {
    const limit = Math.min(100, Math.max(1, parseInt(req.query.limit ?? "30", 10) || 30));
    const col = await getCollection();
    const items = await col.find({}).sort({ createdAt: -1 }).limit(limit).toArray();
    res.json({
      items: items.map((d) => ({
        _id: d._id.toHexString(),
        label: d.label,
        note: d.note,
        createdAt: d.createdAt,
      })),
    });
  } catch (e) {
    res.status(500).json({ error: String(e.message) });
  }
});

/**
 * Estatísticas de chunks por shard (lê `config.chunks` via mongos).
 * Reflete a distribuição esperada com shard key hashed em _id.
 */
app.get("/api/stats", async (_req, res) => {
  try {
    await client.connect();
    const cfg = client.db("config");
    const collMeta = await cfg.collection("collections").findOne({ _id: NS });
    const chunkMatch =
      collMeta?.uuid != null ? { uuid: collMeta.uuid } : { ns: NS };
    const byShard = await cfg
      .collection("chunks")
      .aggregate([
        { $match: chunkMatch },
        { $group: { _id: "$shard", chunkCount: { $sum: 1 } } },
        { $sort: { chunkCount: -1 } },
      ])
      .toArray();

    const col = client.db(DB_NAME).collection(COLLECTION);
    const total = await col.countDocuments({});

    const shardsInfo = await client.db("admin").command({ listShards: 1 });
    const shardIds = (shardsInfo.shards ?? []).map((s) => s._id);

    const chunkByShard = Object.fromEntries(
      byShard.map((r) => [r._id, r.chunkCount]),
    );

    /** Um documento por shard: contagem física no nó (via mongos + $collStats) */
    const collStats = await col
      .aggregate([{ $collStats: { storageStats: {} } }])
      .toArray();
    const documentsByShard = Object.fromEntries(
      collStats.map((d) => [
        d.shard,
        Number(d.storageStats?.count ?? 0),
      ]),
    );

    const perShard = shardIds.map((shard) => ({
      shard,
      chunks: chunkByShard[shard] ?? 0,
      documents: documentsByShard[shard] ?? 0,
    }));

    res.json({
      namespace: NS,
      shardKey: { _id: "hashed" },
      totalDocuments: total,
      perShard,
      chunksPerShard: perShard.map(({ shard, chunks }) => ({ shard, chunks })),
      shards: (shardsInfo.shards ?? []).map((s) => ({ _id: s._id, host: s.host })),
    });
  } catch (e) {
    res.status(500).json({ error: String(e.message) });
  }
});

/** Explain de busca por _id — útil para ver roteamento ao shard */
app.get("/api/explain/:id", async (req, res) => {
  try {
    const col = await getCollection();
    let oid;
    try {
      oid = new ObjectId(req.params.id);
    } catch {
      return res.status(400).json({ error: "id inválido (ObjectId hex)" });
    }
    const plan = await col.find({ _id: oid }).explain("executionStats");
    res.json(plan);
  } catch (e) {
    res.status(500).json({ error: String(e.message) });
  }
});

const PORT = process.env.PORT ?? 3000;
app.listen(PORT, () => {
  console.log(`App http://localhost:${PORT} → MongoDB ${MONGODB_URI} db=${DB_NAME}`);
});

process.on("SIGINT", async () => {
  await client.close().catch(() => {});
  process.exit(0);
});
