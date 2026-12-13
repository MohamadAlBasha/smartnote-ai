import 'dotenv/config';

const required = ['DATABASE_URL', 'JWT_SECRET'];
for (const key of required) {
  if (!process.env[key]) {
    console.error(`Missing required env var: ${key}. Copy .env.example to .env and fill it in.`);
    process.exit(1);
  }
}

export const env = {
  port: Number(process.env.PORT || 4000),
  clientUrl: process.env.CLIENT_URL || 'http://localhost:5173',
  jwtSecret: process.env.JWT_SECRET,
  jwtExpiresIn: process.env.JWT_EXPIRES_IN || '7d',
  databaseUrl: process.env.DATABASE_URL,

  llmProvider: process.env.LLM_PROVIDER || 'anthropic',
  anthropicKey: process.env.ANTHROPIC_API_KEY,
  anthropicModel: process.env.ANTHROPIC_MODEL || 'claude-sonnet-5-5',
  openaiKey: process.env.OPENAI_API_KEY,
  openaiModel: process.env.OPENAI_MODEL || 'gpt-4o-mini',
  geminiKey: process.env.GEMINI_API_KEY,
  // Alias that always points to Google's current Flash model (free tier)
  geminiModel: process.env.GEMINI_MODEL || 'gemini-flash-latest',
  // Lighter model used automatically when the main one is overloaded
  geminiFallbackModel: process.env.GEMINI_FALLBACK_MODEL ?? 'gemini-flash-lite-latest',

  // english (default) | auto
  outputLanguage: (process.env.OUTPUT_LANGUAGE || 'english').toLowerCase(),

  embeddingProvider: process.env.EMBEDDING_PROVIDER || 'openai',
  embeddingModel: process.env.EMBEDDING_MODEL || 'text-embedding-3-small',
  embeddingDim: Number(process.env.EMBEDDING_DIM || 1536),
  voyageKey: process.env.VOYAGE_API_KEY,

  ocrProvider: process.env.OCR_PROVIDER || 'llm',
  googleVisionKey: process.env.GOOGLE_VISION_API_KEY,
  trocrUrl: process.env.TROCR_SERVICE_URL || 'http://localhost:8000',

  storageProvider: process.env.STORAGE_PROVIDER || 'local',
  cloudinary: {
    cloud_name: process.env.CLOUDINARY_CLOUD_NAME,
    api_key: process.env.CLOUDINARY_API_KEY,
    api_secret: process.env.CLOUDINARY_API_SECRET,
  },
  supabase: {
    url: process.env.SUPABASE_URL,
    key: process.env.SUPABASE_SERVICE_KEY,
    bucket: process.env.SUPABASE_BUCKET || 'notes',
  },
};
