// File storage: local disk (dev), Cloudinary, or Supabase Storage.
import fs from 'node:fs/promises';
import path from 'node:path';
import crypto from 'node:crypto';
import { v2 as cloudinary } from 'cloudinary';
import { createClient } from '@supabase/supabase-js';
import { env } from '../config/env.js';

export const LOCAL_DIR = path.resolve('uploads');
let supabase;

const extFor = (mime) => ({
  'image/jpeg': 'jpg', 'image/png': 'png', 'image/webp': 'webp',
  'image/heic': 'heic', 'application/pdf': 'pdf',
  'application/vnd.openxmlformats-officedocument.wordprocessingml.document': 'docx',
}[mime] || 'bin');

/** Stores a file and returns its public URL. */
export async function saveFile({ buffer, mimetype }, userId) {
  const key = `${userId}/${Date.now()}-${crypto.randomBytes(6).toString('hex')}.${extFor(mimetype)}`;

  if (env.storageProvider === 'cloudinary') {
    cloudinary.config(env.cloudinary);
    const result = await new Promise((resolve, reject) => {
      cloudinary.uploader
        .upload_stream({ folder: `smartnote/${userId}`, resource_type: 'auto' }, (err, r) => (err ? reject(err) : resolve(r)))
        .end(buffer);
    });
    return result.secure_url;
  }

  if (env.storageProvider === 'supabase') {
    supabase ??= createClient(env.supabase.url, env.supabase.key);
    const { error } = await supabase.storage.from(env.supabase.bucket).upload(key, buffer, { contentType: mimetype });
    if (error) throw error;
    return supabase.storage.from(env.supabase.bucket).getPublicUrl(key).data.publicUrl;
  }

  const file = path.join(LOCAL_DIR, key);
  await fs.mkdir(path.dirname(file), { recursive: true });
  await fs.writeFile(file, buffer);
  return `/uploads/${key}`;
}

/** Loads a stored file back into memory (used when re-running OCR). */
export async function loadFile(url) {
  if (url.startsWith('/uploads/')) {
    const buffer = await fs.readFile(path.join(LOCAL_DIR, url.replace('/uploads/', '')));
    const mimetype = url.endsWith('.pdf') ? 'application/pdf'
      : url.endsWith('.docx') ? 'application/vnd.openxmlformats-officedocument.wordprocessingml.document'
      : 'image/jpeg';
    return { buffer, mimetype };
  }
  const res = await fetch(url);
  if (!res.ok) throw new Error(`Could not download ${url}`);
  return {
    buffer: Buffer.from(await res.arrayBuffer()),
    mimetype: res.headers.get('content-type') || 'image/jpeg',
  };
}
