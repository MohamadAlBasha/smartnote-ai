FROM node:22-slim
WORKDIR /app
COPY package*.json ./
RUN npm install --omit=dev
COPY . .
EXPOSE 4000
# Create/upgrade tables, then start the API
CMD ["sh", "-c", "node src/db/migrate.js && node src/index.js"]
