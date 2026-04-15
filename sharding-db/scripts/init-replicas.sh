#!/bin/bash
set -euo pipefail

wait_mongo() {
  local host="$1"
  local max=60
  local i=0
  until mongosh --host "$host" --quiet --eval "db.adminCommand('ping').ok" >/dev/null 2>&1; do
    i=$((i + 1))
    if [ "$i" -ge "$max" ]; then
      echo "timeout waiting for $host"
      exit 1
    fi
    sleep 2
  done
}

echo "Waiting for mongod processes..."
wait_mongo mongo-config:27017
wait_mongo mongo-shard1:27017
wait_mongo mongo-shard2:27017

echo "Initiating config server replica set..."
mongosh --host mongo-config:27017 --quiet --eval '
 try {
    rs.status();
  } catch (e) {
    rs.initiate({
      _id: "configReplSet",
      configsvr: true,
      members: [{ _id: 0, host: "mongo-config:27017" }]
    });
  }
'

echo "Initiating shard1 replica set..."
mongosh --host mongo-shard1:27017 --quiet --eval '
  try {
    rs.status();
  } catch (e) {
    rs.initiate({
      _id: "shard1rs",
      members: [{ _id: 0, host: "mongo-shard1:27017" }]
    });
  }
'

echo "Initiating shard2 replica set..."
mongosh --host mongo-shard2:27017 --quiet --eval '
  try {
    rs.status();
  } catch (e) {
    rs.initiate({
      _id: "shard2rs",
      members: [{ _id: 0, host: "mongo-shard2:27017" }]
    });
  }
'

echo "Waiting for replica set primaries..."
sleep 8
echo "Replica sets ready."
