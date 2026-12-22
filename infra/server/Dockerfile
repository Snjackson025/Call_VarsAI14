FROM node:20-alpine
WORKDIR /app
ENV NODE_ENV=production PORT=8080
COPY package.json ./
# Optional: job history is stored in Postgres only when the 'pg' driver is present.
RUN npm install --omit=dev --no-audit --no-fund pg@8 || true
COPY index.js shardRouter.js ./
USER node
EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=5s --retries=3 CMD wget -qO- http://127.0.0.1:8080/health >/dev/null || exit 1
CMD ["node", "index.js"]
