import { defineRailway, github, project, service } from "railway/iac";
// This repository manages only its own resources in the environment. Other
// repositories export their own partial name.
// See https://docs.railway.com/infrastructure-as-code#multi-repo-projects
export const partial = "KuoteX";
export default defineRailway(() => {
  const KuoteX = service("KuoteX", {
    source: github("NebeZallow/KuoteX", { branch: "main", checkSuites: false }),
    build: { buildEnvironment: "V3", builder: "DOCKERFILE", dockerfilePath: "Dockerfile", watchPatterns: ["/functions/**", "/server/mtproto_transport/*.py", "/Dockerfile", "/.dockerignore", "/railway.toml"] },
    healthcheck: "/healthz",
    healthcheckTimeout: 90,
    replicas: { "iad": 1 },
    networking: { privateNetworkEndpoint: "kuotex" },
  });

  return project("fantastic-miracle", {
    variables: { managed: false },
    resources: [KuoteX],
  });
});
