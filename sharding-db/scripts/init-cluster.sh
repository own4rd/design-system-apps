#!/bin/bash
set -euo pipefail

ROUTER="mongo-router:27017"

wait_mongos() {
  local max=60
  local i=0
  until mongosh --host "$ROUTER" --quiet --eval "db.adminCommand('ping').ok" >/dev/null 2>&1; do
    i=$((i + 1))
    if [ "$i" -ge "$max" ]; then
      echo "timeout waiting for mongos"
      exit 1
    fi
    sleep 2
  done
}

echo "Waiting for mongos..."
wait_mongos

echo "Adding shards (idempotent)..."
mongosh --host "$ROUTER" --quiet --eval '
  function addShardIfNew(conn) {
    try {
      sh.addShard(conn);
    } catch (e) {
      const m = String(e);
      if (!m.includes("already exists") && !m.includes("duplicate")) throw e;
    }
  }
  addShardIfNew("shard1rs/mongo-shard1:27017");
  addShardIfNew("shard2rs/mongo-shard2:27017");
'

echo "Enabling sharding on shardDemo with HASH on _id..."
mongosh --host "$ROUTER" --quiet --eval '
  const dbn = "shardDemo";
  const coll = "items";
  const ns = dbn + "." + coll;

  sh.enableSharding(dbn);

  const adb = db.getSiblingDB(dbn);
  if (!adb.getCollectionNames().includes(coll)) {
    adb.createCollection(coll);
  }

  try {
    sh.shardCollection(ns, { _id: "hashed" });
  } catch (e) {
    const msg = String(e);
    if (!msg.includes("already sharded") && !msg.includes("is already distributed")) {
      throw e;
    }
  }

  print("Namespace " + ns + " uses hashed sharding on _id.");
'

echo "Cluster routing configured."
