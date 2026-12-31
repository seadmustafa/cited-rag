FROM node:24-alpine AS build
# Built from the main folder, because the sign-in screens share a script and styles with the Keycloak theme.
WORKDIR /app/web
COPY web/package.json web/package-lock.json ./
RUN npm ci
COPY keycloak/themes /app/keycloak/themes
COPY web .
RUN npx vite build --mode keycloak

FROM nginx:1.29-alpine
COPY web/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/web/dist /usr/share/nginx/html
