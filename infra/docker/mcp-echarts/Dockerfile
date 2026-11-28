FROM node:22-bookworm-slim

# Registry is build-arg configurable: the default works from mainland China,
# override with --build-arg NPM_REGISTRY=https://registry.npmjs.org elsewhere.
ARG NPM_REGISTRY=https://registry.npmmirror.com

RUN npm install --global --omit=dev --registry="${NPM_REGISTRY}" mcp-echarts@0.7.1 \
    && npm cache clean --force

EXPOSE 3033

CMD ["mcp-echarts", "-t", "streamable", "-p", "3033"]
