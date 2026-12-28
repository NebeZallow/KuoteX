FROM node:22-bookworm-slim
RUN apt-get update && apt-get install -y --no-install-recommends python3 python3-cryptography \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /srv/kuotex/functions
ENV NODE_ENV=production KUOTEX_MTP_BRIDGE=1
COPY functions/package.json functions/package-lock.json ./
RUN npm ci --omit=dev --no-audit --no-fund
COPY functions/mtproto-bridge.js functions/story-push.js functions/railway.js functions/photos.js functions/gemini.js functions/delivery.js functions/phone-change.js functions/phone-handler.js functions/vip.js functions/vip-providers.js ./
COPY functions/catalog/stars.json ./catalog/
COPY server/mtproto_transport/ ../server/mtproto_transport/
USER node
CMD ["node", "railway.js"]
