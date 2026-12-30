# The page and its small server in one image. From the root of the repository:
#   docker build -f web/server/Dockerfile -t florilege-web .
FROM rust:1.100.1-slim@sha256:ad7ede69a91f2774ba938f9beeb7971568f056854f269b7be7b27cfb4d72062e AS faces
RUN rustup target add wasm32-unknown-unknown
WORKDIR /src/web/faces
COPY web/faces .
RUN cargo build --release --locked --target wasm32-unknown-unknown

FROM eclipse-temurin:25-jdk@sha256:a3004be8af9de358fb952d3535a3c3475d16d32430b9dff29f91a6fb8f9c8677 AS site
WORKDIR /src
COPY . .
COPY --from=faces /src/web/faces/target/wasm32-unknown-unknown/release/florilege_faces.wasm /faces.wasm
# Maven Central sometimes refuses for a while (429): with what it gave already kept, building again goes on from there.
RUN --mount=type=cache,target=/root/.gradle cd web && ../gradlew -p . --no-daemon -Pfaces=/faces.wasm site \
    && chmod -R u=rwX,go=rX build/site

FROM nginxinc/nginx-unprivileged:1.31.7-alpine@sha256:b5047b9b76845eac124358373c6852377c52e4b05834a47647e955dd91cb8f1e
EXPOSE 8080
HEALTHCHECK CMD wget -q -O /dev/null http://127.0.0.1:8080/health || exit 1
ENV NGINX_ENTRYPOINT_LOCAL_RESOLVERS=1 NGINX_ENVSUBST_FILTER="IMMICH_URL|NGINX_LOCAL_RESOLVERS"
COPY --from=site /src/web/build/site /site
# A checkout may keep its files to its owner: the server runs as somebody else. 755 since the folder made here gets it too.
COPY --chmod=755 web/server/nginx.conf.template /etc/nginx/templates/default.conf.template
