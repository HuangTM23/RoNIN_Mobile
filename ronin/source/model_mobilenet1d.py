import torch
import torch.nn as nn
import math

class HSwish(nn.Module):
    def forward(self, x):
        return x * nn.functional.relu6(x + 3., inplace=True) / 6.

class HSigmoid(nn.Module):
    def forward(self, x):
        return nn.functional.relu6(x + 3., inplace=True) / 6.

class SEModule(nn.Module):
    def __init__(self, channel, reduction=4):
        super(SEModule, self).__init__()
        self.avg_pool = nn.AdaptiveAvgPool1d(1)
        self.fc = nn.Sequential(
            nn.Linear(channel, channel // reduction, bias=False),
            nn.ReLU(inplace=True),
            nn.Linear(channel // reduction, channel, bias=False),
            HSigmoid()
        )

    def forward(self, x):
        b, c, _ = x.size()
        y = self.avg_pool(x).view(b, c)
        y = self.fc(y).view(b, c, 1)
        return x * y.expand_as(x)

class Bottleneck(nn.Module):
    def __init__(self, in_size, out_size, kernel_size, stride, exp_size, se=False, nl='RE'):
        super(Bottleneck, self).__init__()
        self.stride = stride
        assert stride in [1, 2]
        self.nl = nn.ReLU(inplace=True) if nl == 'RE' else HSwish()

        self.use_res_connect = self.stride == 1 and in_size == out_size

        if exp_size == in_size:
            self.conv = nn.Sequential(
                # dw
                nn.Conv1d(in_size, in_size, kernel_size, stride, kernel_size // 2, groups=in_size, bias=False),
                nn.BatchNorm1d(in_size),
                self.nl,
                # se
                SEModule(in_size) if se else nn.Identity(),
                # pw-linear
                nn.Conv1d(in_size, out_size, 1, 1, 0, bias=False),
                nn.BatchNorm1d(out_size),
            )
        else:
            self.conv = nn.Sequential(
                # pw
                nn.Conv1d(in_size, exp_size, 1, 1, 0, bias=False),
                nn.BatchNorm1d(exp_size),
                self.nl,
                # dw
                nn.Conv1d(exp_size, exp_size, kernel_size, stride, kernel_size // 2, groups=exp_size, bias=False),
                nn.BatchNorm1d(exp_size),
                self.nl,
                # se
                SEModule(exp_size) if se else nn.Identity(),
                # pw-linear
                nn.Conv1d(exp_size, out_size, 1, 1, 0, bias=False),
                nn.BatchNorm1d(out_size),
            )

    def forward(self, x):
        if self.use_res_connect:
            return x + self.conv(x)
        else:
            return self.conv(x)

class MobileNetV3Small(nn.Module):
    def __init__(self, num_inputs=6, num_outputs=2, dropout=0.2):
        super(MobileNetV3Small, self).__init__()
        
        # Initial convolution
        # Stride 2 to reduce dimension early
        self.conv1 = nn.Conv1d(num_inputs, 16, 3, 2, 1, bias=False)
        self.bn1 = nn.BatchNorm1d(16)
        self.hs1 = HSwish()

        # Bottleneck blocks configuration: k, exp, out, se, nl, s
        # Adapted from standard MobileNetV3 Small
        self.bneck = nn.Sequential(
            Bottleneck(16, 16, 3, 2, 16, se=True, nl='RE'),
            Bottleneck(16, 24, 3, 2, 72, se=False, nl='RE'),
            Bottleneck(24, 24, 3, 1, 88, se=False, nl='RE'),
            Bottleneck(24, 40, 5, 2, 96, se=True, nl='HS'),
            Bottleneck(40, 40, 5, 1, 240, se=True, nl='HS'),
            Bottleneck(40, 40, 5, 1, 240, se=True, nl='HS'),
            Bottleneck(40, 48, 5, 1, 120, se=True, nl='HS'),
            Bottleneck(48, 48, 5, 1, 144, se=True, nl='HS'),
            Bottleneck(48, 96, 5, 2, 288, se=True, nl='HS'),
            Bottleneck(96, 96, 5, 1, 576, se=True, nl='HS'),
            Bottleneck(96, 96, 5, 1, 576, se=True, nl='HS'),
        )

        self.conv2 = nn.Conv1d(96, 576, 1, 1, 0, bias=False)
        self.bn2 = nn.BatchNorm1d(576)
        self.hs2 = HSwish()
        
        self.linear3 = nn.Conv1d(576, 1280, 1, 1, 0, bias=False)
        self.hs3 = HSwish()
        
        self.dropout = nn.Dropout(dropout)
        self.linear4 = nn.Linear(1280, num_outputs)

    def forward(self, x):
        out = self.hs1(self.bn1(self.conv1(x)))
        out = self.bneck(out)
        out = self.hs2(self.bn2(self.conv2(out)))
        
        # Global pooling
        out = nn.functional.adaptive_avg_pool1d(out, 1)
        
        out = self.hs3(self.linear3(out))
        out = out.view(out.size(0), -1)
        out = self.dropout(out)
        out = self.linear4(out)
        return out

    def get_num_params(self):
        return sum(p.numel() for p in self.parameters() if p.requires_grad)
