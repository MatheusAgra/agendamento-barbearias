FROM node:24-alpine AS build
WORKDIR /build

COPY package.json package-lock.json ./
COPY frontend/package.json ./frontend/
RUN npm ci

COPY frontend/index.html frontend/tsconfig.json frontend/vite.config.ts ./frontend/
COPY frontend/src ./frontend/src
RUN npm run build:frontend

FROM nginx:1.27-alpine
COPY frontend/nginx.conf /etc/nginx/nginx.conf
COPY --from=build /build/frontend/dist/ /usr/share/nginx/html/
EXPOSE 80
