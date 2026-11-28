# sentinel: binário estático numa imagem sem shell nem gerenciador de pacotes.
FROM golang:1.27 AS build
WORKDIR /src
COPY go.mod go.sum ./
RUN go mod download
COPY . .
RUN CGO_ENABLED=0 go build -trimpath -ldflags="-s -w" -o /out/sentinel ./cmd/sentinel

FROM gcr.io/distroless/static-debian12:nonroot
COPY --from=build /out/sentinel /sentinel
EXPOSE 8081
ENTRYPOINT ["/sentinel"]
