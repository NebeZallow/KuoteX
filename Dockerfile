FROM node:22-bookworm-slim
WORKDIR /srv/kuotex
ENV NODE_ENV=production
COPY functions/package.json functions/package-lock.json ./
RUN npm ci --omit=dev --no-audit --no-fund
COPY functions/story-push.js functions/railway.js functions/photos.js functions/gemini.js functions/delivery.js functions/phone-change.js functions/phone-handler.js functions/vip.js functions/vip-providers.js ./
COPY functions/catalog/stars.json ./catalog/
USER node
CMD ["node", "railway.js"]
