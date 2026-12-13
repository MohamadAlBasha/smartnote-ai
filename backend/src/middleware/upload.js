import multer from 'multer';

const DOCX = 'application/vnd.openxmlformats-officedocument.wordprocessingml.document';
const ALLOWED = ['image/jpeg', 'image/png', 'image/webp', 'image/heic', 'image/heif', 'application/pdf', DOCX];

export const upload = multer({
  storage: multer.memoryStorage(),
  limits: { fileSize: 15 * 1024 * 1024, files: 20 },
  fileFilter: (req, file, cb) => {
    // Some phones send Word files as a generic type; trust the .docx extension.
    if (/\.docx$/i.test(file.originalname || '')) file.mimetype = DOCX;
    if (ALLOWED.includes(file.mimetype)) cb(null, true);
    else cb(Object.assign(new Error('Upload photos (JPG, PNG, WEBP, HEIC), PDF or Word (.docx) files.'), { status: 400 }));
  },
});
