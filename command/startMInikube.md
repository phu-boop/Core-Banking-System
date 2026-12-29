# Minikube & Kubernetes – Command Cheat Sheet

> Ghi chú các lệnh thường dùng để khởi động, kiểm tra và quản trị Kubernetes cluster local cho Core Banking System.

## 1. Start / Stop Minikube

### Start cluster

```bash
minikube start
```

### Stop cluster

```bash
minikube stop
```

### Delete cluster

```bash
minikube delete
```

> `delete` sẽ xóa Kubernetes cluster và các tài nguyên bên trong cluster. Không chạy nếu chưa muốn reset môi trường.

## 2. Check Cluster Status

### Check Minikube status

```bash
minikube status
```

### Check Kubernetes nodes

```bash
kubectl get nodes -o wide
```

### Check all Pods across namespaces

```bash
kubectl get pods -A
```

### Check current Kubernetes context

```bash
kubectl config current-context
```

### Check cluster information

```bash
kubectl cluster-info
```

## 3. Kubernetes Dashboard (UI)

### Open Dashboard

```bash
minikube dashboard
```

### Open Dashboard without automatically opening browser

```bash
minikube dashboard --url
```

> Dashboard hỗ trợ quan sát và quản lý Kubernetes resources thông qua giao diện web.

## 4. Namespace Management

### List namespaces

```bash
kubectl get namespaces
```

### View Core Banking resources

```bash
kubectl get all -n core-banking
```

### Switch default namespace

```bash
kubectl config set-context --current --namespace=core-banking
```

### Switch back to default namespace

```bash
kubectl config set-context --current --namespace=default
```

## 5. Pod Management

### List Pods

```bash
kubectl get pods -n core-banking
```

### Watch Pods in real time

```bash
kubectl get pods -n core-banking -w
```

### Describe a Pod

```bash
kubectl describe pod <pod-name> -n core-banking
```

### View Pod logs

```bash
kubectl logs <pod-name> -n core-banking
```

### Follow Pod logs

```bash
kubectl logs -f <pod-name> -n core-banking
```

### Execute shell inside a Pod

```bash
kubectl exec -it <pod-name> -n core-banking -- sh
```

## 6. Deployment Management

### List Deployments

```bash
kubectl get deployments -n core-banking
```

### Describe Deployment

```bash
kubectl describe deployment <deployment-name> -n core-banking
```

### Restart Deployment

```bash
kubectl rollout restart deployment/<deployment-name> -n core-banking
```

### Check rollout status

```bash
kubectl rollout status deployment/<deployment-name> -n core-banking
```

## 7. Service & Networking

### List Services

```bash
kubectl get services -n core-banking
```

### List Ingress

```bash
kubectl get ingress -n core-banking
```

### Port forward a Service

```bash
kubectl port-forward service/<service-name> 8080:8080 -n core-banking
```

## 8. Resource Monitoring

### Check CPU / Memory usage

```bash
kubectl top nodes
kubectl top pods -n core-banking
```

> Cần Metrics Server hoạt động để sử dụng `kubectl top`.

## 9. Useful Minikube Commands

### Open Kubernetes addons

```bash
minikube addons list
```

### Enable Metrics Server

```bash
minikube addons enable metrics-server
```

### List Docker images inside Minikube

```bash
minikube image ls
```

### Load a local Docker image

```bash
minikube image load <image-name>:<tag>
```

---

## Quick Reference

| Task | Command |
|---|---|
| Start | `minikube start` |
| Stop | `minikube stop` |
| Status | `minikube status` |
| Dashboard | `minikube dashboard` |
| Nodes | `kubectl get nodes` |
| All Pods | `kubectl get pods -A` |
| Core Banking | `kubectl get all -n core-banking` |
| Pod logs | `kubectl logs -f <pod> -n core-banking` |
| Deployments | `kubectl get deployments -n core-banking` |
| Services | `kubectl get services -n core-banking` |
| Cluster info | `kubectl cluster-info` |