import numpy as np
import matplotlib.pyplot as plt
import os
import argparse

class DriftSuppressor:
    def __init__(self, trajectory, tolerance_deg=10.0):
        """
        trajectory: (N, 2) numpy array of (x, y) positions.
        tolerance_deg: Tolerance in degrees to snap to a dominant direction.
        """
        self.traj = trajectory
        self.tolerance = np.deg2rad(tolerance_deg)
        
    def get_headings(self):
        diffs = self.traj[1:] - self.traj[:-1]
        # Handle zero velocity cases to avoid NaN
        norms = np.linalg.norm(diffs, axis=1)
        valid_mask = norms > 1e-6
        
        headings = np.zeros(len(diffs))
        if np.any(valid_mask):
            headings[valid_mask] = np.arctan2(diffs[valid_mask, 1], diffs[valid_mask, 0])
            
        # Fill invalid headings with previous valid one
        for i in range(1, len(headings)):
            if not valid_mask[i]:
                headings[i] = headings[i-1]
                
        # Pad the last one
        return np.append(headings, headings[-1])

    def find_dominant_rotation(self):
        """
        Finds the rotation that aligns the trajectory best with the coordinate axes.
        Returns angle in radians.
        """
        headings = self.get_headings()
        # Weighted by velocity/step length would be better, but simple average is a start
        # Use only moving parts
        diffs = self.traj[1:] - self.traj[:-1]
        norms = np.linalg.norm(diffs, axis=1)
        valid = norms > 0.05  # threshold for moving
        
        if not np.any(valid):
            return 0.0
            
        valid_headings = headings[:-1][valid]
        
        best_rotation = 0
        min_cost = float('inf')
        
        # Test rotations from 0 to 90 degrees
        test_rotations = np.linspace(0, np.pi/2, 90)
        
        for rot in test_rotations:
            # Rotate headings by -rot
            aligned = valid_headings - rot
            
            # Map to [-pi/4, pi/4] domain (mod pi/2)
            # We want deviation from nearest multiple of pi/2
            # dist = min | h - k*pi/2 |
            
            # (h + pi/4) % (pi/2) - pi/4  maps to [-pi/4, pi/4]
            # ideally we want this to be close to 0
            
            aligned_mod = (aligned + np.pi/4) % (np.pi/2) - np.pi/4
            cost = np.mean(np.abs(aligned_mod))
            
            if cost < min_cost:
                min_cost = cost
                best_rotation = rot
                
        return best_rotation

    def apply_correction(self):
        rot = self.find_dominant_rotation()
        print(f"Dominant rotation found: {np.rad2deg(rot):.2f} degrees")
        
        headings = self.get_headings()
        velocities = np.linalg.norm(self.traj[1:] - self.traj[:-1], axis=1)
        
        new_traj = np.zeros_like(self.traj)
        new_traj[0] = self.traj[0]
        
        current_pos = self.traj[0]
        
        corrected_count = 0
        total_steps = len(velocities)
        
        for i in range(len(velocities)):
            v = velocities[i]
            h = headings[i]
            
            # Align h to dominant frame
            h_aligned = h - rot
            
            # Find nearest canonical direction
            k = np.round(h_aligned / (np.pi / 2))
            nearest_canonical = k * (np.pi / 2)
            
            # Calculate deviation
            deviation = abs(h_aligned - nearest_canonical)
            
            final_h = h
            if deviation < self.tolerance and v > 0.0005:
                final_h = nearest_canonical + rot
                corrected_count += 1
                
            # Update position
            dx = v * np.cos(final_h)
            dy = v * np.sin(final_h)
            
            current_pos = current_pos + np.array([dx, dy])
            new_traj[i+1] = current_pos
            
        print(f"Corrected {corrected_count}/{total_steps} steps ({corrected_count/total_steps*100:.1f}%)")
        return new_traj

    def detect_corners(self, threshold_deg=45.0, window_size=50):
        """
        Detects sharp turns (corners).
        Returns indices of detected corners.
        """
        headings = self.get_headings()
        # Unwrap headings to handle -pi/pi crossing
        headings_unwrapped = np.unwrap(headings)
        
        corners = []
        # Simple sliding window to find large changes
        half_window = window_size // 2
        
        for i in range(half_window, len(headings) - half_window):
            # Change in heading over the window
            delta = abs(headings_unwrapped[i + half_window] - headings_unwrapped[i - half_window])
            if np.rad2deg(delta) > threshold_deg:
                # Check if it's a local maximum of change to avoid multiple detections for one turn
                if len(corners) == 0 or i - corners[-1] > window_size:
                     corners.append(i)
                     
        return np.array(corners)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--input_file', type=str, required=True, help='Path to .npy file from RoNIN output')
    parser.add_argument('--output_dir', type=str, default='output/ddc_result')
    args = parser.parse_args()
    
    if not os.path.exists(args.output_dir):
        os.makedirs(args.output_dir)
        
    data = np.load(args.input_file)
    # data is [N, 4] -> pred_x, pred_y, gt_x, gt_y
    
    pos_pred = data[:, :2]
    pos_gt = data[:, 2:]
    
    suppressor = DriftSuppressor(pos_pred, tolerance_deg=15.0)
    pos_corrected = suppressor.apply_correction()
    corners = suppressor.detect_corners()
    print(f"Detected {len(corners)} corners.")

    # Calculate metrics
    def compute_ate(pred, gt):
        # Align first point
        pred_aligned = pred - pred[0] + gt[0]
        return np.mean(np.linalg.norm(pred_aligned - gt, axis=1))

    ate_orig = compute_ate(pos_pred, pos_gt)
    ate_corr = compute_ate(pos_corrected, pos_gt)
    
    print(f"Original ATE: {ate_orig:.4f}")
    print(f"Corrected ATE: {ate_corr:.4f}")
    
    # Plot
    plt.figure(figsize=(14, 6))
    
    plt.subplot(1, 2, 1)
    plt.plot(pos_gt[:, 0], pos_gt[:, 1], 'k--', label='Ground Truth', alpha=0.7)
    plt.plot(pos_pred[:, 0], pos_pred[:, 1], 'b-', label=f'Original RoNIN (ATE={ate_orig:.2f})', alpha=0.6)
    plt.plot(pos_corrected[:, 0], pos_corrected[:, 1], 'r-', label=f'With DDC (ATE={ate_corr:.2f})')
    
    if len(corners) > 0:
        plt.scatter(pos_pred[corners, 0], pos_pred[corners, 1], c='orange', marker='x', s=100, label='Corners', zorder=5)

    plt.axis('equal')
    plt.legend()
    plt.title('Dominant Direction Correction Result')
    
    plt.subplot(1, 2, 2)
    headings = suppressor.get_headings()
    plt.hist(headings, bins=90, alpha=0.7, color='blue', label='Headings')
    
    # Mark dominant directions
    rot = suppressor.find_dominant_rotation()
    for i in range(-2, 3):
        angle = rot + i * (np.pi / 2)
        plt.axvline(angle, color='red', linestyle='--', label='Dom Dir' if i == 0 else "")
        
    plt.title(f'Heading Histogram (Rot={np.rad2deg(rot):.2f} deg)')
    plt.legend()
    
    filename = os.path.basename(args.input_file).replace('.npy', '_ddc.png')
    save_path = os.path.join(args.output_dir, filename)
    plt.savefig(save_path)
    print(f"Plot saved to {save_path}")

if __name__ == '__main__':
    main()
