FROM node:22-bookworm-slim

RUN npm install --global --omit=dev mcp-echarts@0.7.1 \
    && npm cache clean --force

EXPOSE 3033

CMD ["mcp-echarts", "-t", "streamable", "-p", "3033"]
