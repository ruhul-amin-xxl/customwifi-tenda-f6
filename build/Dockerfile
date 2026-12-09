# Reproducible build container for Tenda F6 Minimal OS (RTL8196E + RTL8192ER, 1 MiB / 8 MiB)
# Created by Ruhul Amin Bokshi
FROM python:3.12-slim

WORKDIR /workspace
COPY build/ /workspace/build/
COPY overlay/ /workspace/overlay/
COPY tests/ /workspace/tests/

RUN chmod +x /workspace/build/build.sh /workspace/build/build_minimal_os.py

ENTRYPOINT ["/workspace/build/build.sh"]
