FROM node:24-alpine
WORKDIR /app
COPY package*.json ./
RUN npm ci --omit=dev --ignore-scripts
COPY server/ server/
COPY mac-web/ mac-web/
COPY install/Orbit.apk install/
ENV HOST=0.0.0.0 PORT=3000
EXPOSE 3000
USER node
CMD ["node","server/index.cjs"]
