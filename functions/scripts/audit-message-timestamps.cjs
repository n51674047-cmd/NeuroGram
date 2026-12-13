#!/usr/bin/env node
'use strict';

// Read-only audit. It prints aggregate counts only; it never writes or logs message data.
const admin = require('firebase-admin');

const projectId =
  process.env.GCLOUD_PROJECT ||
  process.env.GOOGLE_CLOUD_PROJECT ||
  process.env.DEVSHELL_PROJECT_ID;

admin.initializeApp({
  credential: admin.credential.applicationDefault(),
  ...(projectId ? { projectId } : {})
});

async function main() {
  const db = admin.firestore();
  const { FieldPath, Timestamp } = admin.firestore;
  let cursor = null;
  let total = 0;
  let missingCreatedAt = 0;
  let missingClientCreatedAt = 0;
  let missingBoth = 0;

  for (;;) {
    let query = db.collectionGroup('messages')
      .orderBy(FieldPath.documentId())
      .limit(500);
    if (cursor) query = query.startAfter(cursor);

    const page = await query.get();
    if (page.empty) break;

    for (const doc of page.docs) {
      const data = doc.data();
      const hasCreatedAt = data.createdAt instanceof Timestamp;
      const hasClientCreatedAt = data.clientCreatedAt instanceof Timestamp;
      total += 1;
      if (!hasCreatedAt) missingCreatedAt += 1;
      if (!hasClientCreatedAt) missingClientCreatedAt += 1;
      if (!hasCreatedAt && !hasClientCreatedAt) missingBoth += 1;
    }

    cursor = page.docs[page.docs.length - 1];
    if (page.size < 500) break;
  }

  console.log(JSON.stringify({
    projectId: projectId || 'application-default',
    collectionGroup: 'messages',
    documentsScanned: total,
    missingCreatedAt,
    missingClientCreatedAt,
    missingBoth,
    scannedAt: new Date().toISOString(),
    writesPerformed: 0
  }, null, 2));
}

main().then(() => process.exit(0)).catch(error => {
  console.error('Timestamp audit failed:', error.message);
  process.exit(1);
});
