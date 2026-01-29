#!/bin/bash
# GitHub 上传脚本

set -e

echo "========================================="
echo "RoNIN Mobile - GitHub 上传助手"
echo "========================================="
echo ""

# 颜色定义
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
NC='\033[0m' # No Color

# 检查 git
echo -e "${YELLOW}[1/6] 检查 Git...${NC}"
if ! command -v git &> /dev/null; then
    echo -e "${RED}错误: Git 未安装${NC}"
    exit 1
fi
git --version

# 进入项目目录
cd "$(dirname "$0")"
PROJECT_DIR=$(pwd)
echo -e "项目目录: $PROJECT_DIR"

# 检查仓库状态
echo ""
echo -e "${YELLOW}[2/6] 检查 Git 仓库...${NC}"
if [ -d ".git" ]; then
    echo "已有 Git 仓库"
    git remote -v
else
    echo "初始化新 Git 仓库..."
    git init
fi

# 配置 Git (如果未配置)
echo ""
echo -e "${YELLOW}[3/6] 检查 Git 配置...${NC}"
if ! git config user.email &> /dev/null; then
    echo -e "${YELLOW}请配置 Git 用户信息:${NC}"
    read -p "Git 用户名: " git_name
    read -p "Git 邮箱: " git_email
    git config user.name "$git_name"
    git config user.email "$git_email"
fi
git config user.name
git config user.email

# 检查大文件
echo ""
echo -e "${YELLOW}[4/6] 检查大文件...${NC}"
# 查找大于 50MB 的文件
LARGE_FILES=$(find ronin android -type f -size +50M 2>/dev/null || true)
if [ -n "$LARGE_FILES" ]; then
    echo -e "${RED}警告: 发现以下大文件 (>50MB):${NC}"
    echo "$LARGE_FILES"
    echo ""
    echo "这些文件已被 .gitignore 排除，不会上传。"
fi

# 添加文件
echo ""
echo -e "${YELLOW}[5/6] 添加文件到 Git...${NC}"

# 先清理不需要的文件
echo "清理临时文件..."
rm -rf android/.gradle android/build android/app/build android/*.iml
rm -rf ronin/__pycache__ ronin/source/__pycache__
rm -rf ronin/output ronin/checkpoint

# 添加文件
git add .gitignore
git add README.md
git add ronin/source/
git add ronin/lists/
git add ronin/*.py
[ -f ronin/requirements.txt ] && git add ronin/requirements.txt
git add ronin/*.md
git add android/app/src/
git add android/*.gradle
[ -f android/gradlew ] && git add android/gradlew
[ -f android/gradle.properties ] && git add android/gradle.properties
[ -f android/settings.gradle ] && git add android/settings.gradle
[ -d android/gradle ] && git add android/gradle/
git add android/*.md

# 显示状态
echo ""
echo "待提交文件:"
git status --short

# 提交
echo ""
read -p "确认提交? (y/n): " confirm
if [ "$confirm" != "y" ]; then
    echo "取消提交"
    exit 0
fi

read -p "提交信息 (默认: 'Initial commit'): " commit_msg
commit_msg=${commit_msg:-"Initial commit"}

git commit -m "$commit_msg"

# 连接远程仓库
echo ""
echo -e "${YELLOW}[6/6] 连接远程仓库...${NC}"
echo ""
echo "请先在 GitHub 创建新仓库 (不要初始化 README)"
echo "然后输入仓库地址，例如:"
echo "  https://github.com/username/RoNIN-Mobile.git"
echo "  git@github.com:username/RoNIN-Mobile.git"
echo ""
read -p "GitHub 仓库地址: " repo_url

if [ -n "$repo_url" ]; then
    # 检查是否已有远程仓库
    if git remote | grep -q origin; then
        git remote set-url origin "$repo_url"
    else
        git remote add origin "$repo_url"
    fi
    
    echo ""
    echo -e "${GREEN}推送到 GitHub...${NC}"
    git branch -M main
    git push -u origin main
    
    echo ""
    echo -e "${GREEN}=========================================${NC}"
    echo -e "${GREEN}上传成功!${NC}"
    echo -e "${GREEN}=========================================${NC}"
    echo ""
    echo "仓库地址: $repo_url"
else
    echo "未提供仓库地址，提交保存在本地。"
    echo "稍后可以用以下命令推送:"
    echo "  git remote add origin <你的仓库地址>"
    echo "  git push -u origin main"
fi
