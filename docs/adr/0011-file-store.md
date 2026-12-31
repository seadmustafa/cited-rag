# ADR 11. Files go through the S3 interface, to a folder

**Status:** accepted, built in phase 2

## Context

The original files have to be kept, because a citation points to them. The first plan named MinIO, whose open-source edition has [reached its end of life](https://www.docker.com/blog/minio-end-of-life-how-to-stay-patched-and-audit-ready-with-docker-els/). The replacement must start with one container on a laptop and be easy to exchange for a hosted service.

## Decision

The API speaks S3 through the AWS SDK. In `compose.yaml` the other side is [Versity S3 Gateway](https://github.com/versity/versitygw), which stores each object as a file in a folder. The API uses four operations only: create a bucket, put, get and delete.

## Alternatives

| Option | For | Against |
| --- | --- | --- |
| MinIO | Best known | No more security updates for the open-source edition |
| SeaweedFS, Garage | Made for many machines | More parts and more settings than one folder needs |
| Files in PostgreSQL | One transaction for everything | Backups and memory grow with every scan-sized file |
| A folder, without S3 | Nothing to run | Has to be rewritten for the public demo |
| **S3 interface on a folder** | One small container, Apache 2 licence, files can be looked at with ordinary tools | A smaller project than the others |

## Consequences

- Production needs an address, a bucket and a key. No code changes.
- The store and the database have no common transaction. So a file is stored before its row and removed after it, through the table `file_removal`, which is worked through until it is empty.
- If the API stops between storing a file and writing its job, that file stays without a row. Nobody can reach it. A sweep for such files belongs to phase 8.
- Row-level security does not cover files. The API reads the key of a file from a row that the reader may see, and nobody else talks to the store.
